// 拼装带原文、字幕、AI 分析和证据帧的阅读文档。比较来源更新前后的版本，理解哪些内容应该重新关联。
package io.github.jzcool666.videodesk.reading;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.analysis.AgentCheckpointService;
import io.github.jzcool666.videodesk.dto.AgentState;
import io.github.jzcool666.videodesk.dto.AnalysisResult;
import io.github.jzcool666.videodesk.dto.TranscriptSegment;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.entity.MediaFile;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.infrastructure.storage.MinioUtils;
import io.github.jzcool666.videodesk.mapper.AgentCheckpointMapper;
import io.github.jzcool666.videodesk.media.MediaService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VideoReadingServiceTest {
    MediaService media = mock(MediaService.class);
    AgentCheckpointService checkpoints = mock(AgentCheckpointService.class);
    AgentCheckpointMapper mapper = mock(AgentCheckpointMapper.class);
    MinioUtils storage = mock(MinioUtils.class);
    ObjectMapper json = new ObjectMapper();
    SubtitleService subtitles=mock(SubtitleService.class);
    VideoReadingService service = new VideoReadingService(media,
            id -> io.github.jzcool666.videodesk.parsing.ParsedMedia.of(checkpoints.loadContext(id)),
            new io.github.jzcool666.videodesk.parsing.CheckpointAnalysisResultReader(mapper, json), storage, json,subtitles);
    String frame = "http://storage/bucket/evidence-frames/real.jpg";

    @BeforeEach void setup() {
        when(subtitles.current(5L)).thenReturn(SubtitleService.Bundle.empty());
        var file = new MediaFile(); file.setId(5L); file.setUserId(7L);
        file.setFilename("source.mp4");file.setDisplayName("研究备注");
        when(media.requireOwnedMedia(5L, 7L)).thenReturn(file);
        when(storage.isManagedFile(frame, "evidence-frames")).thenReturn(true);
        when(checkpoints.loadContext(5L)).thenReturn(context("Source original", List.of(frame)));
    }
    VideoContext context(String text, List<String> frames) {
        return new VideoContext("private-object", "", List.of(new VideoContext.VideoSegment(
                60000,120000,text,List.of("Screen original"),frames)));
    }

    @Test void legacySerializationAndVersionRemainUnchangedWhileNewFramesCarryRealTimes() throws Exception {
        String old="{\"source\":\"private-object\",\"userGoal\":\"\",\"segments\":[{\"startMs\":60000,\"endMs\":120000,\"transcript\":\"Source original\",\"ocrTexts\":[\"Screen original\"],\"evidenceFrames\":[\""+frame+"\"]}]}";
        assertEquals(old,json.writeValueAsString(context("Source original",List.of(frame))));
        assertEquals(old,json.writeValueAsString(json.readValue(old,VideoContext.class)));
        assertNull(service.read(7,5).chapters().getFirst().frames().getFirst().timestampMs());
        when(checkpoints.loadContext(5L)).thenReturn(new VideoContext("private-object","",List.of(new VideoContext.VideoSegment(
                60000,120000,"Source original",List.of("Screen original"),List.of(frame),List.of(new VideoContext.FrameRef(frame,73456L))))));
        assertEquals(73456L,service.read(7,5).chapters().getFirst().frames().getFirst().timestampMs());
        assertFalse(service.read(7,5).chapters().getFirst().frames().getFirst().label().contains("未记录"));
    }
    @Test void subtitlesChangeOnlyReadingIdentityAndKeepParsedOriginalAndSavedResults(){
        var before=service.read(7,5);
        when(subtitles.current(5L)).thenReturn(new SubtitleService.Bundle(1,"sample.srt","d".repeat(64),List.of(new TranscriptSegment(65000,68000,"Imported subtitle"))));
        var after=service.read(7,5);
        assertNotEquals(before.sourceVersion(),after.sourceVersion());assertEquals(before.chapters(),after.chapters());
        assertEquals(65000,VideoReadingService.selectionChapter(after,"subtitle-0").startMs());
        assertNull(VideoReadingService.selectionChapter(after,"subtitle-99"));
        verify(checkpoints,never()).saveContext(anyLong(),any());
    }

    @Test void keepsParsedOriginalsSeparateFromAiAndVersionsContent() throws Exception {
        var result = new AnalysisResult("Analysis",List.of("AI conclusion"),List.of(
                new AnalysisResult.Evidence(60000,"ASR","model quote","AI interpretation"),
                new AnalysisResult.Evidence(120000,"OCR","outside","not here")),List.of(),List.of());
        String originalVersion = service.read(7,5).sourceVersion();
        when(mapper.latestCompletedResult(5L)).thenReturn(json.writeValueAsString(new AgentState(
                "Original goal",null,result,null,1,originalVersion)));
        var document = service.read(7,5);
        assertEquals("研究备注",document.media().displayTitle());
        assertEquals("Source original",document.chapters().getFirst().transcript());
        assertEquals("AI interpretation",document.chapters().getFirst().commentary().getFirst().claim());
        assertEquals(1,document.chapters().getFirst().commentary().size());
        assertTrue(document.chapters().getFirst().frames().getFirst().label().contains("精确时间未记录"));
        assertEquals(document.sourceVersion(),service.read(7,5).sourceVersion());
        when(checkpoints.loadContext(5L)).thenReturn(context("New source",List.of(frame)));
        assertNotEquals(document.sourceVersion(),service.read(7,5).sourceVersion());
        assertNull(service.read(7,5).analysis());
        assertFalse(service.read(7,5).legacyAnalysis().isBlank());
        assertTrue(service.read(7,5).chapters().getFirst().commentary().isEmpty());
        verify(storage,never()).readableSource(anyString()); // GET does not fan out to object storage.
    }
    @Test void ownershipIsCheckedBeforePrivateContextOrStorage() {
        when(media.requireOwnedMedia(5L,8L)).thenThrow(new SecurityException("denied"));
        assertThrows(SecurityException.class,()->service.read(8,5));
        assertThrows(SecurityException.class,()->service.frame(8,5,"v","segment-0",0));
        verifyNoInteractions(checkpoints,mapper,storage);
    }
    @Test void refusesOldVersionsUnsafeRefsWrongIndexesAndMissingObjects() {
        var version = service.read(7,5).sourceVersion();
        assertThrows(BusinessException.class,()->service.frame(7,5,"old-version","segment-0",0));
        assertThrows(NoSuchElementException.class,()->service.frame(7,5,version,"segment-1",0));
        assertThrows(NoSuchElementException.class,()->service.frame(7,5,version,"segment-0",-1));
        assertThrows(NoSuchElementException.class,()->service.frame(7,5,version,"segment-0",0));
        when(storage.managedFileExists(frame,"evidence-frames")).thenReturn(true);
        when(storage.readableSource(frame)).thenReturn("signed-object-url");
        assertEquals("signed-object-url",service.frame(7,5,version,"segment-0",0));
        when(checkpoints.loadContext(5L)).thenReturn(context("Source original",List.of(
                "/tmp/source.mp4#timestampMs=60000","https://example.test/image.jpg")));
        assertTrue(service.read(7,5).chapters().getFirst().frames().isEmpty());
    }
    @Test void capsFrameReferencesAndHandlesUnparsedAndLegacyResults() {
        when(checkpoints.loadContext(5L)).thenReturn(context("original",List.of(frame,frame,frame,frame)));
        var view=service.read(7,5);
        assertEquals(3,view.chapters().getFirst().frames().size());
        assertThrows(NoSuchElementException.class,()->service.frame(7,5,view.sourceVersion(),"segment-0",3));
        var file=media.requireOwnedMedia(5L,7L);file.setAiSummary("Old saved analysis");
        when(checkpoints.loadContext(5L)).thenReturn(null);
        when(mapper.latestCompletedResult(5L)).thenReturn("legacy-invalid-json");
        var legacyView=service.read(7,5);
        assertNull(legacyView.analysis());assertEquals("Old saved analysis",legacyView.legacyAnalysis());
        assertTrue(legacyView.chapters().isEmpty());
    }
}
