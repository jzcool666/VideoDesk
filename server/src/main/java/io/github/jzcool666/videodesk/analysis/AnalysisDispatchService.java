// 分析提交入口把一次点击变成一条可后台执行的消息。沿 submit 看锁定视频、检查重复、检查配额和入队的先后顺序。
package io.github.jzcool666.videodesk.analysis;

import io.github.jzcool666.videodesk.infrastructure.redis.RedisKeys;
import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.dto.AgentFeedback;
import io.github.jzcool666.videodesk.dto.AnalysisMode;
import io.github.jzcool666.videodesk.dto.AnalysisTaskMsg;
import io.github.jzcool666.videodesk.dto.TaskStage;
import io.github.jzcool666.videodesk.dto.TaskStatus;
import io.github.jzcool666.videodesk.entity.MediaFile;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.infrastructure.events.TaskEventService;
import io.github.jzcool666.videodesk.media.MediaService;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class AnalysisDispatchService {

    private static final Logger log = LoggerFactory.getLogger(AnalysisDispatchService.class);
    private static final int USER_REQUESTS_PER_MINUTE = 5;
    private static final int GLOBAL_REQUESTS_PER_MINUTE = 30;
    private static final Duration ACTIVE_TTL = Duration.ofHours(6);

    private final AiService aiService;
    private final MediaService mediaService;
    private final StringRedisTemplate redisTemplate;
    private final AiQuotaService quota;
    private final TaskEventService taskEventService;
    private final AnalysisTaskTimingService timing;
    private final AnalysisOutbox outbox;

    public AnalysisDispatchService(AiService aiService,
                                   MediaService mediaService,
                                   StringRedisTemplate redisTemplate,
                                   AiQuotaService quota,
                                   TaskEventService taskEventService,
                                   AnalysisTaskTimingService timing, AnalysisOutbox outbox) {
        this.aiService = aiService;
        this.mediaService = mediaService;
        this.redisTemplate = redisTemplate;
        this.quota = quota;
        this.taskEventService = taskEventService;
        this.timing = timing;this.outbox=outbox;
    }

    /** 兼容旧调用方:未指定模式时按 GENERAL 提交。 */
    @org.springframework.transaction.annotation.Transactional
    public SubmissionResult submit(MediaFile mediaFile, String goal, AgentFeedback revision) {
        return submit(mediaFile, goal, revision, AnalysisMode.GENERAL);
    }

    @org.springframework.transaction.annotation.Transactional
    public SubmissionResult submit(MediaFile mediaFile, String goal, AgentFeedback revision, AnalysisMode mode) {
        AnalysisMode resolvedMode = mode == null ? AnalysisMode.GENERAL : mode;
        Long mediaId = mediaFile.getId();
        String action = revision == null
                ? AnalysisTaskMsg.START_ANALYSIS
                : AnalysisTaskMsg.REVISE_ANALYSIS;
        String contentHash = revision == null ? contentHash(mediaId) : "media-" + mediaId;
        String goalDigest = AnalysisTaskKeys.goalDigest(goal, resolvedMode);
        String activeKey = AnalysisTaskKeys.active(AnalysisTaskKeys.mediaScope(mediaId), goalDigest);
        // 锁住视频记录后再查同一目标和模式的活跃任务。两个页面同时点分析时，后一次提交可在扣配额之前识别重复。
        if(!outbox.lockMedia(mediaId))return SubmissionResult.FAILED;
        if(outbox.active(mediaId,goal,resolvedMode))return SubmissionResult.DUPLICATE;
        if(!tryAcquireQuota(mediaFile.getUserId()))return SubmissionResult.RATE_LIMITED;
        if(revision!=null)aiService.stageRevision(revision,resolvedMode);
        timing.begin(mediaId,goal,resolvedMode);
        // 把待投递消息写入当前事务；提交后由 AnalysisOutbox 投递 RocketMQ。跟进 VideoAnalysisConsumer.onMessage 可看到后台执行入口。
        outbox.enqueue(new AnalysisTaskMsg(mediaId,action,contentHash,goal,resolvedMode.name()),()->
            taskEventService.publishAnalysis(mediaId,goal,resolvedMode,
                TaskStatus.of(TaskStatus.State.QUEUED,"任务已进入持久分析队列"),TaskStage.QUEUED));
        return SubmissionResult.ACCEPTED;
    }

    public boolean isActive(Long mediaId, String goal) {
        return isActive(mediaId, goal, AnalysisMode.GENERAL);
    }

    public boolean isActive(Long mediaId, String goal, AnalysisMode mode) {
        if(outbox.active(mediaId,goal,mode==null?AnalysisMode.GENERAL:mode))return true;
        String goalDigest=AnalysisTaskKeys.goalDigest(goal,mode);
        return Boolean.TRUE.equals(redisTemplate.hasKey(AnalysisTaskKeys.active(AnalysisTaskKeys.mediaScope(mediaId),goalDigest)));
    }

    /**
     * 追问和证据检索同样会触发模型调用，统一复用分析配额，避免绕过成本护栏。
     */
    public void requireAiQuota(Long userId) {
        try {
            if (!tryAcquireQuota(userId)) {
                throw new BusinessException(ErrorCode.RATE_LIMITED, "AI 请求过于频繁，请稍后再试");
            }
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("ai_rate_limiter_unavailable userId={}", userId, e);
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "AI 服务限流器暂不可用，请稍后再试");
        }
    }

    private boolean tryAcquireQuota(Long userId) {
        return quota.tryAcquire(userId);
    }

    private String contentHash(Long mediaId) {
        return AnalysisTaskKeys.normalizeContentHash(
                mediaId, mediaService.contentHash(mediaId));
    }

    public enum SubmissionResult {
        ACCEPTED,
        RATE_LIMITED,
        DUPLICATE,
        FAILED
    }
}
