// 后台任务发布进度，Redis 把通知分发给监听实例，再由本机的 SSE 连接推给浏览器。
// subscribe 还负责提供连接时的状态快照。
package io.github.jzcool666.videodesk.infrastructure.events;

import io.github.jzcool666.videodesk.analysis.AnalysisTaskKeys;
import io.github.jzcool666.videodesk.analysis.AnalysisTaskTimingService;
import io.github.jzcool666.videodesk.dto.AnalysisMode;
import io.github.jzcool666.videodesk.dto.TaskEvent;
import io.github.jzcool666.videodesk.dto.TaskStage;
import io.github.jzcool666.videodesk.dto.TaskStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** 后端阶段变化发布到这里，SSE 订阅者只关心事件，不反向依赖业务服务。 */
@Service
public class TaskEventService implements MessageListener {

    public static final String ANALYSIS = "analysis";
    public static final String TRANSCRIPTION = "transcription";
    public static final String REDIS_CHANNEL = "videodesk:task-events";

    private static final Logger log = LoggerFactory.getLogger(TaskEventService.class);
    private static final long STREAM_TIMEOUT_MS = 30 * 60 * 1000L;

    private final ConcurrentHashMap<String, CopyOnWriteArrayList<Subscription>> subscribers =
            new ConcurrentHashMap<>();
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final AnalysisTaskTimingService timing;

    public TaskEventService(StringRedisTemplate redisTemplate, ObjectMapper objectMapper, AnalysisTaskTimingService timing) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.timing = timing;
    }

    public SseEmitter subscribe(Long mediaId,
                                String type,
                                String goal,
                                TaskStatus initialStatus,
                                TaskStage stage) {
        return subscribe(mediaId, type, goal, AnalysisMode.GENERAL, initialStatus, stage);
    }

    public SseEmitter subscribe(Long mediaId,
                                String type,
                                String goal,
                                AnalysisMode mode,
                                TaskStatus initialStatus,
                                TaskStage stage) {
        return subscribe(mediaId, type, goal, mode, () -> TaskEvent.of(initialStatus, stage));
    }

    /** Register before querying state so completion during the query cannot fall into a gap. */
    public SseEmitter subscribe(Long mediaId, String type, String goal, AnalysisMode mode,
                                Supplier<TaskEvent> initialEvent) {
        String key = key(mediaId, type, goal, mode);
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        Subscription subscription = new Subscription(emitter);
        emitter.onCompletion(() -> remove(key, subscription));
        emitter.onTimeout(() -> remove(key, subscription));
        emitter.onError(error -> remove(key, subscription));
        // Registration and removal must use the same per-key map operation. Otherwise the last
        // disconnect can remove an empty list between computeIfAbsent and add, orphaning this stream.
        subscribers.compute(key, (ignored, emitters) -> {
            CopyOnWriteArrayList<Subscription> current =
                    emitters == null ? new CopyOnWriteArrayList<>() : emitters;
            current.add(subscription);
            return current;
        });
        try {
            send(key, subscription, initialEvent.get(), true);
        } catch (RuntimeException error) {
            remove(key, subscription);
            emitter.completeWithError(error);
            throw error;
        }
        return emitter;
    }

    public void publishAnalysis(Long mediaId, String goal, TaskStatus status, TaskStage stage) {
        publishAnalysis(mediaId, goal, AnalysisMode.GENERAL, status, stage);
    }

    public void publishAnalysis(Long mediaId,
                                String goal,
                                AnalysisMode mode,
                                TaskStatus status,
                                TaskStage stage) {
        if (status.state()==TaskStatus.State.COMPLETED || status.state()==TaskStatus.State.FAILED) timing.finish(mediaId,goal,mode);
        publish(key(mediaId, ANALYSIS, goal, mode), TaskEvent.of(status.withTiming(timing.current(mediaId,goal,mode)), stage));
    }

    public void publishTranscription(Long mediaId, TaskStatus status, TaskStage stage) {
        publish(key(mediaId, TRANSCRIPTION, "", AnalysisMode.GENERAL), TaskEvent.of(status, stage));
    }

    private void publish(String key, TaskEvent event) {
        try {
            String payload = objectMapper.createObjectNode()
                    .put("key", key)
                    .set("event", objectMapper.valueToTree(event))
                    .toString();
            Long receivers = redisTemplate.convertAndSend(REDIS_CHANNEL, payload);
            if (receivers == null || receivers == 0) publishLocal(key, event);
        } catch (RuntimeException e) {
            log.warn("task_event_redis_publish_failed key={}", key, e);
            publishLocal(key, event);
        }
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            JsonNode payload = objectMapper.readTree(message.getBody());
            publishLocal(
                    payload.path("key").asText(),
                    objectMapper.treeToValue(payload.path("event"), TaskEvent.class));
        } catch (Exception e) {
            log.warn("task_event_redis_message_invalid", e);
        }
    }

    private void publishLocal(String key, TaskEvent event) {
        List<Subscription> emitters = subscribers.get(key);
        if (emitters == null) return;
        emitters.forEach(subscription -> send(key, subscription, event, false));
    }

    private void send(String key, Subscription subscription, TaskEvent event, boolean initial) {
        synchronized (subscription) {
            // 新订阅先注册再读初始状态，两者之间可能已经收到了实时通知。有了更新的事件，就丢弃迟到的快照。
            if (subscription.closed || (initial && subscription.liveEventDelivered)) return;
            if (!initial) subscription.liveEventDelivered = true;
            try {
                subscription.emitter.send(SseEmitter.event().name("task-status").data(event));
                if (event.terminal()) {
                    remove(key, subscription);
                    subscription.emitter.complete();
                }
            } catch (IOException | RuntimeException e) {
                remove(key, subscription);
                subscription.emitter.completeWithError(e);
                log.debug("task_event_stream_closed key={}", key);
            }
        }
    }

    private void remove(String key, Subscription subscription) {
        synchronized (subscription) {
            subscription.closed = true;
            subscribers.computeIfPresent(key, (ignored, emitters) -> {
                emitters.remove(subscription);
                return emitters.isEmpty() ? null : emitters;
            });
        }
    }

    private static final class Subscription {
        private final SseEmitter emitter;
        private boolean liveEventDelivered;
        private boolean closed;

        private Subscription(SseEmitter emitter) { this.emitter = emitter; }
    }

    private String key(Long mediaId, String type, String goal, AnalysisMode mode) {
        String suffix = ANALYSIS.equals(type)
                ? AnalysisTaskKeys.goalDigest(goal, mode)
                : "default";
        return type + ":" + mediaId + ":" + suffix;
    }
}
