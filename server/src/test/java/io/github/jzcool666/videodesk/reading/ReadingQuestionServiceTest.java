// 用不同账号、来源版本和重复请求调用 submit，检查哪些情况先返回旧任务、哪些在扣配额前就被拒绝。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.ReadingQuestionModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.dto.MediaSummary;
import io.github.jzcool666.videodesk.exception.BusinessException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReadingQuestionServiceTest {
    VideoReadingService reading=mock(VideoReadingService.class);
    ReadingQuestionRepository repository=mock(ReadingQuestionRepository.class);
    AiQuotaService quota=mock(AiQuotaService.class);
    ReadingFrameImages images=mock(ReadingFrameImages.class);
    ReadingQuestionService service=new ReadingQuestionService(reading,repository,quota,images);
    String version="a".repeat(64),request="11111111-1111-1111-1111-111111111111";
    Snapshot snapshot=new Snapshot(version,"segment-0",0,60000,"ASR","literal","Why?");
    Submit input(boolean retry,int attempt){return new Submit(version,"segment-0","ASR","literal","Why?",request,retry,attempt);}
    Row row(String status,int attempt){return new Row(1,10,request,version,status,attempt,"{}",null,null,null);}
    @BeforeEach void setup(){
        when(repository.lockMedia(7,10)).thenReturn(true);
        when(reading.read(7,10)).thenReturn(new ReadingDocument(new MediaSummary(10L,"video.mp4","COMPLETED",null,null),version,"",null,false,"",
            List.of(new ReadingDocument.Chapter("segment-0","片段01",0,60000,"literal transcript",List.of("SCREEN"),List.of(),List.of()))));
    }
    @Test void duplicatesReuseSavedTaskWithoutQuotaOrModelCalls(){
        var saved=row("COMPLETED",1);when(repository.find(10,request)).thenReturn(saved);when(repository.snapshot(saved)).thenReturn(snapshot);
        service.submit(7,10,input(false,0));service.history(7,10,version);
        verifyNoInteractions(quota);verify(repository,never()).insert(anyLong(),anyString(),any());
    }
    @Test void selectionComesOnlyFromOwnedCurrentOriginalAndServerTimestamps(){
        service.submit(7,10,input(false,0));
        verify(repository).insert(10,request,snapshot);verify(quota).requireAiQuota(7L);
        clearInvocations(quota,repository);
        assertThrows(BusinessException.class,()->service.submit(7,10,new Submit(version,"segment-0","OCR","literal","Why?",request,false,0)));
        assertThrows(BusinessException.class,()->service.submit(7,10,new Submit(version,"segment-99","ASR","literal","Why?",request,false,0)));
        assertThrows(BusinessException.class,()->service.submit(7,10,new Submit("b".repeat(64),"segment-0","ASR","literal","Why?",request,false,0)));
        verifyNoInteractions(quota);
    }
    @Test void ownershipIsCheckedBeforeAnyPrivateReading(){
        assertThrows(BusinessException.class,()->service.submit(8,10,input(false,0)));
        verifyNoInteractions(reading,quota);
    }
    @Test void reusedRequestCannotChangeItsQuestionOrSource(){
        var saved=row("COMPLETED",1);when(repository.find(10,request)).thenReturn(saved);
        when(repository.snapshot(saved)).thenReturn(new Snapshot(version,"segment-0",0,60000,"ASR","literal","Another question"));
        assertThrows(BusinessException.class,()->service.submit(7,10,input(false,0)));verifyNoInteractions(quota);
    }
    @Test void failedTasksRequireExplicitMatchingBoundedRetry(){
        var failed=row("FAILED",2);when(repository.find(10,request)).thenReturn(failed);when(repository.snapshot(failed)).thenReturn(snapshot);
        service.submit(7,10,input(false,0));verifyNoInteractions(quota);
        assertThrows(BusinessException.class,()->service.submit(7,10,input(true,1)));
        service.submit(7,10,input(true,2));verify(quota).requireAiQuota(7L);verify(repository).retry(failed);
        var exhausted=row("FAILED",3);when(repository.find(10,request)).thenReturn(exhausted);when(repository.snapshot(exhausted)).thenReturn(snapshot);
        assertThrows(BusinessException.class,()->service.submit(7,10,input(true,3)));
    }
    @Test void activeAndHistoryLimitsAreEnforcedBeforeQuota(){
        when(repository.active(10)).thenReturn(1);
        assertThrows(BusinessException.class,()->service.submit(7,10,input(false,0)));
        when(repository.active(10)).thenReturn(0);when(repository.count(10,version)).thenReturn(50);
        assertThrows(BusinessException.class,()->service.submit(7,10,input(false,0)));verifyNoInteractions(quota);
    }
    @Test void visualRequestUsesOnlyAdvertisedOwnedFrameAndFreezesServerMetadata(){
        var doc=reading.read(7,10);
        when(reading.read(7,10)).thenReturn(new ReadingDocument(doc.media(),version,"",null,false,"",
                List.of(new ReadingDocument.Chapter("segment-0","片段01",0,60000,"literal transcript",List.of("SCREEN"),List.of(),List.of(new ReadingDocument.Frame(0,"frame",12345L))))));
        var reference=new VideoReadingService.FrameSource("managed/image.png",12345L);
        var identity=new FrameIdentity(0,"managed/image.png",12345L,"d".repeat(64));
        when(reading.frameSource(7,10,version,"segment-0",0)).thenReturn(reference);
        when(images.freeze(0,reference)).thenReturn(identity);
        service.submit(7,10,new Submit(version,"segment-0","FRAME","","What is visible?",request,false,0,0));
        verify(repository).insert(10,request,new Snapshot(version,"segment-0",0,60000,"FRAME","","What is visible?",identity));
        clearInvocations(quota);
        assertThrows(BusinessException.class,()->service.submit(7,10,new Submit(version,"segment-0","FRAME","","What?",request,false,0,1)));
        assertThrows(BusinessException.class,()->service.submit(7,10,new Submit(version,"segment-0","FRAME","Injected transcript","What?",request,false,0,0)));
        verifyNoInteractions(quota);
    }
    @Test void historyImageRequiresCurrentOwnedQuestionAndUnchangedBytes(){
        var saved=row("COMPLETED",1);
        var identity=new FrameIdentity(0,"managed/image.png",12345L,"d".repeat(64));
        when(repository.findById(10,1)).thenReturn(saved);
        when(repository.snapshot(saved)).thenReturn(new Snapshot(version,"segment-0",0,60000,"FRAME","","What?",identity));
        when(images.dataUrl(identity)).thenReturn("data:image/png;base64,fixture");
        assertEquals("data:image/png;base64,fixture",service.frame(7,10,1,version));
        when(images.dataUrl(identity)).thenThrow(new ReadingQuestionModel.Failure("changed"));
        assertThrows(BusinessException.class,()->service.frame(7,10,1,version));
        clearInvocations(images);
        assertThrows(BusinessException.class,()->service.frame(7,10,2,version));
        assertThrows(BusinessException.class,()->service.frame(7,10,1,"b".repeat(64)));
        verifyNoInteractions(images,quota);
    }
    @Test void importedSubtitlesUseTheirOwnLiteralTextAndExactTimes(){
        var doc=reading.read(7,10);
        when(reading.read(7,10)).thenReturn(new ReadingDocument(doc.media(),version,"",null,false,"",doc.chapters(),
                new SubtitleService.Bundle(1,"sample.srt","d".repeat(64),List.of(new io.github.jzcool666.videodesk.dto.TranscriptSegment(1250,3750,"Imported subtitle")))));
        service.submit(7,10,new Submit(version,"subtitle-0","SUBTITLE","Imported subtitle","Why?",request,false,0));
        verify(repository).insert(10,request,new Snapshot(version,"subtitle-0",1250,3750,"SUBTITLE","Imported subtitle","Why?"));
        clearInvocations(quota);
        assertThrows(BusinessException.class,()->service.submit(7,10,new Submit(version,"subtitle-0","ASR","Imported subtitle","Why?",request,false,0)));
        verifyNoInteractions(quota);
    }
}
