// 看两个容易混淆的场景：只有转写时补做画面解析，复用自己的分析时保留原证据帧引用。
package io.github.jzcool666.videodesk.analysis;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import io.github.jzcool666.videodesk.analysis.mode.ModeRegistry;
import io.github.jzcool666.videodesk.dto.AgentState;
import io.github.jzcool666.videodesk.dto.AnalysisMode;
import io.github.jzcool666.videodesk.dto.AnalysisResult;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.entity.MediaFile;
import io.github.jzcool666.videodesk.mapper.MediaFileMapper;
import io.github.jzcool666.videodesk.parsing.ParsedMedia;
import io.github.jzcool666.videodesk.parsing.ParsedMediaStore;
import io.github.jzcool666.videodesk.parsing.EvidenceFrameCopier;
import io.github.jzcool666.videodesk.infrastructure.storage.MinioUtils;
import io.github.jzcool666.videodesk.infrastructure.events.TaskEventService;
import io.github.jzcool666.videodesk.infrastructure.model.DeepSeekUtils;
import io.github.jzcool666.videodesk.media.MediaService;
import io.github.jzcool666.videodesk.parsing.VideoContextService;
import io.github.jzcool666.videodesk.retrieval.LongVideoContextService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;

class AiServicePersistenceTest {
    @Test
    void analysisAfterStandaloneTranscriptionCompletesVisualsUsingCapturedSourceVersion() throws Exception {
        var mapper = mock(MediaFileMapper.class);
        var media = new MediaFile();media.setId(7L);media.setUserId(3L);media.setFilePath("source");
        when(mapper.selectById(7L)).thenReturn(media);
        var partial = ParsedMedia.of(new VideoContext("source", "", List.of(
                new VideoContext.VideoSegment(0, 1000, "retained speech", List.of(), List.of())), false));
        var complete = new VideoContext("source", "goal", List.of(
                new VideoContext.VideoSegment(0, 1000, "retained speech", List.of("screen"), List.of("frame"))), true);
        var parsed = mock(ParsedMediaStore.class);when(parsed.read(7L)).thenReturn(partial);
        when(parsed.save(7L,complete,partial.sourceVersion())).thenReturn(ParsedMediaStore.SaveOutcome.SAVED);
        var video = mock(VideoContextService.class);when(video.completeVisuals(partial,"goal",null)).thenReturn(complete);
        var locks = mock(RedissonClient.class);var lock = mock(org.redisson.api.RLock.class);
        when(locks.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(),any(java.util.concurrent.TimeUnit.class))).thenReturn(true);
        var loop = mock(AgentLoopService.class);
        when(loop.run(eq(7L),eq(complete),any())).thenReturn(new AgentState("goal",null,
                new AnalysisResult("summary",List.of("done"),List.of(),List.of(),List.of()),null,1));
        var service = new AiService(mapper,video,mock(LongVideoContextService.class),loop,
                mock(AgentCheckpointService.class),parsed,mock(EvidenceFrameCopier.class),mock(AgentTelemetry.class),
                mock(MediaService.class),mock(TaskEventService.class),locks,mock(StringRedisTemplate.class),
                mock(ModeRegistry.class),mock(DeepSeekUtils.class),new ObjectMapper());
        service.asyncAnalyze(7L,"goal",AnalysisMode.GENERAL);
        verify(video).completeVisuals(partial,"goal",null);
        verify(video,never()).build(anyString(),anyString(),any());
        verify(parsed).save(7L,complete,partial.sourceVersion());
    }
    @Test
    void replayingOwnResultPreservesTheOriginalEvidenceFrameReferences() {
        MediaFileMapper mapper = mock(MediaFileMapper.class);
        MediaFile media = new MediaFile(); media.setId(7L); media.setFilePath("source");
        when(mapper.selectById(7L)).thenReturn(media);
        AgentCheckpointService checkpoints = mock(AgentCheckpointService.class);
        ParsedMediaStore parsed = mock(ParsedMediaStore.class);
        MinioUtils storage = mock(MinioUtils.class);
        when(storage.isManagedFile("evidence-frames/original.jpg", "evidence-frames")).thenReturn(true);
        when(storage.copyManagedFile("evidence-frames/original.jpg", "evidence-frames"))
                .thenReturn("evidence-frames/copied.jpg");
        VideoContext context = new VideoContext("source", "", List.of(
                new VideoContext.VideoSegment(0, 1000, "transcript", List.of(), List.of("evidence-frames/original.jpg"))));
        when(parsed.read(7L)).thenReturn(ParsedMedia.of(context));
        AiService service = new AiService(mapper, mock(VideoContextService.class),
                mock(LongVideoContextService.class), mock(AgentLoopService.class), checkpoints, parsed,
                new EvidenceFrameCopier(storage), mock(AgentTelemetry.class),
                mock(MediaService.class), mock(TaskEventService.class), mock(RedissonClient.class),
                mock(StringRedisTemplate.class), mock(ModeRegistry.class), mock(DeepSeekUtils.class), new ObjectMapper());
        AgentState result = new AgentState("goal", null,
                new AnalysisResult("summary", List.of("done"), List.of(), List.of(), List.of()), null, 1);

        assertFalse(service.reuseResult(7L, 7L, result, AnalysisMode.GENERAL));
        result = result.forSource(ParsedMedia.of(context).sourceVersion());
        assertTrue(service.reuseResult(7L, 7L, result, AnalysisMode.GENERAL));
        verify(parsed, never()).save(anyLong(), any(VideoContext.class), any());
        verifyNoInteractions(storage);
        assertFalse(service.reuseResult(7L, 8L, result, AnalysisMode.GENERAL));
        when(parsed.read(8L)).thenReturn(ParsedMedia.of(context));
        assertFalse(service.reuseResult(7L, 8L, result, AnalysisMode.GENERAL));
        when(parsed.read(7L)).thenReturn(null);
        assertTrue(service.reuseResult(7L, 8L, result, AnalysisMode.GENERAL));
        verify(parsed).save(eq(7L), argThat(reused ->
                reused.segments().getFirst().evidenceFrames().equals(List.of("evidence-frames/copied.jpg"))),
                isNull());
        assertEquals(List.of("evidence-frames/original.jpg"), context.segments().getFirst().evidenceFrames());
    }

    @Test
    void savesSummarySeparatelyAndOnlyFillsMissingTranscript() {
        MediaFileMapper mapper = mock(MediaFileMapper.class);
        AgentCheckpointService checkpoints = mock(AgentCheckpointService.class);
        ParsedMediaStore parsed = mock(ParsedMediaStore.class);
        AgentLoopService loop = mock(AgentLoopService.class);
        MediaFile oldSnapshot = new MediaFile();
        oldSnapshot.setId(7L);
        oldSnapshot.setUserId(3L);
        oldSnapshot.setFilename("original.mp4");
        oldSnapshot.setTranscriptText("stale transcript");
        when(mapper.selectById(7L)).thenReturn(oldSnapshot);
        VideoContext context = new VideoContext("source", "goal", List.of(
                new VideoContext.VideoSegment(0, 1000, "context transcript", List.of(), List.of())));
        when(parsed.read(7L)).thenReturn(ParsedMedia.of(context));
        AgentState result = new AgentState("goal", null,
                new AnalysisResult("summary", List.of("done"), List.of(), List.of(), List.of()), null, 1);
        when(loop.run(eq(7L), any(VideoContext.class), any())).thenReturn(result);
        AiService service = new AiService(mapper, mock(VideoContextService.class),
                mock(LongVideoContextService.class), loop, checkpoints, parsed,
                mock(EvidenceFrameCopier.class), mock(AgentTelemetry.class),
                mock(MediaService.class), mock(TaskEventService.class), mock(RedissonClient.class),
                mock(StringRedisTemplate.class), mock(ModeRegistry.class), mock(DeepSeekUtils.class), new ObjectMapper());

        service.asyncAnalyze(7L, "goal", AnalysisMode.GENERAL);

        ArgumentCaptor<MediaFile> summary = ArgumentCaptor.forClass(MediaFile.class);
        verify(mapper).updateById(summary.capture());
        assertEquals(result.result().toMarkdown(), summary.getValue().getAiSummary());
        assertNull(summary.getValue().getTranscriptText());
        assertNull(summary.getValue().getFilename());
        ArgumentCaptor<MediaFile> transcript = ArgumentCaptor.forClass(MediaFile.class);
        ArgumentCaptor<Wrapper<MediaFile>> condition = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).update(transcript.capture(), condition.capture());
        assertTrue(transcript.getValue().getTranscriptText().contains("context transcript"));
        assertTrue(condition.getValue().getSqlSegment().contains("transcript_text IS NULL"));
        assertTrue(condition.getValue().getSqlSegment().contains("id ="));
    }

}
