// 同一文件内容可对应两条媒体记录。
// 比较不同 mediaId 的提交和同一 mediaId 的重复提交，看去重的实际范围。
package io.github.jzcool666.videodesk.analysis;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.dto.AgentFeedback;
import io.github.jzcool666.videodesk.dto.AnalysisMode;
import io.github.jzcool666.videodesk.dto.AnalysisTaskMsg;
import io.github.jzcool666.videodesk.entity.MediaFile;
import io.github.jzcool666.videodesk.infrastructure.events.TaskEventService;
import io.github.jzcool666.videodesk.media.MediaService;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.junit.jupiter.api.Test;
import org.redisson.api.RRateLimiter;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class AnalysisDispatchServiceTest {
    @Test
    void identicalContentInDifferentMediaRecordsGetsIndependentTasksButSameMediaCannotOverlap() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        Map<String, String> active = new HashMap<>();
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenAnswer(call -> active.putIfAbsent(call.getArgument(0), call.getArgument(1)) == null);
        when(redis.hasKey(anyString())).thenAnswer(call -> active.containsKey(call.getArgument(0)));
        RedissonClient redisson = mock(RedissonClient.class);
        RRateLimiter limiter = mock(RRateLimiter.class);
        when(redisson.getRateLimiter(anyString())).thenReturn(limiter);
        when(limiter.tryAcquire()).thenReturn(true);
        MediaService media = mock(MediaService.class);
        when(media.contentHash(anyLong())).thenReturn("a".repeat(32));
        RocketMQTemplate mq = mock(RocketMQTemplate.class);
        AnalysisTaskTimingService timing=mock(AnalysisTaskTimingService.class);
        AnalysisOutbox outbox=mock(AnalysisOutbox.class);
        when(outbox.lockMedia(anyLong())).thenReturn(true);
        java.util.Set<Long> pending=new java.util.HashSet<>();
        when(outbox.active(anyLong(),anyString(),any())).thenAnswer(call->pending.contains(call.getArgument(0)));
        doAnswer(call->{pending.add(((AnalysisTaskMsg)call.getArgument(0)).getMediaId());return null;}).when(outbox).enqueue(any(),any(Runnable.class));
        AnalysisDispatchService dispatch = new AnalysisDispatchService(mock(AiService.class), media, redis,
                new AiQuotaService(redisson), mock(TaskEventService.class), timing, outbox);
        MediaFile first = new MediaFile(); first.setId(7L); first.setUserId(1L);
        MediaFile second = new MediaFile(); second.setId(8L); second.setUserId(2L);

        assertEquals(AnalysisDispatchService.SubmissionResult.ACCEPTED, dispatch.submit(first, "goal", null));
        assertFalse(dispatch.isActive(8L, "goal"));
        assertEquals(AnalysisDispatchService.SubmissionResult.ACCEPTED, dispatch.submit(second, "goal", null));
        assertEquals(AnalysisDispatchService.SubmissionResult.DUPLICATE, dispatch.submit(first, "goal", null));
        AgentFeedback revision = mock(AgentFeedback.class);
        assertEquals(AnalysisDispatchService.SubmissionResult.DUPLICATE, dispatch.submit(first, "goal", revision));
        assertTrue(dispatch.isActive(7L, "goal"));
        assertTrue(dispatch.isActive(8L, "goal"));
        verify(outbox, times(2)).enqueue(any(AnalysisTaskMsg.class),any(Runnable.class));
        verifyNoInteractions(mq);
        verify(timing,times(2)).begin(anyLong(),eq("goal"),eq(AnalysisMode.GENERAL));
        var ordered=inOrder(timing,outbox);
        ordered.verify(timing).begin(7L,"goal",AnalysisMode.GENERAL);
        ordered.verify(outbox).enqueue(any(AnalysisTaskMsg.class),any(Runnable.class));
    }
}
