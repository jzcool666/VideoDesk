// 检查加载目录、复用已有任务和显式重试的区别，重点看什么时候才需要扣除模型配额。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.TopicOutlineModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.dto.MediaSummary;
import io.github.jzcool666.videodesk.exception.BusinessException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TopicOutlineServiceTest {
    VideoReadingService reading=mock(VideoReadingService.class);
    TopicOutlineRepository repository=mock(TopicOutlineRepository.class);
    AiQuotaService quota=mock(AiQuotaService.class);
    TopicOutlineService service=new TopicOutlineService(reading,repository,quota);
    String version="a".repeat(64);
    @BeforeEach void setup() {
        when(repository.lockMedia(7,10)).thenReturn(true);
        when(reading.read(7,10)).thenReturn(new ReadingDocument(new MediaSummary(10L,"video.mp4","COMPLETED",null,null),version,"",null,false,"",
                List.of(new ReadingDocument.Chapter("segment-0","片段01",0,60000,"literal",List.of(),List.of(),List.of()))));
    }
    Row row(String status,int attempt){return new Row(1,10,version,status,attempt,"{}",null,null,null);}
    @Test void cachedSubmissionConsumesNoQuotaAndGetNeverGenerates() {
        var done=row("COMPLETED",1);when(repository.find(10,version)).thenReturn(done);
        service.submit(7,10,new Submit(version,false,0));service.current(7,10,version);
        verifyNoInteractions(quota);verify(repository,never()).insert(anyLong(),anyString(),any());
    }
    @Test void failedJobsNeedExplicitMatchingRetryWithFiniteAttempts() {
        when(repository.find(10,version)).thenReturn(row("FAILED",2));
        service.submit(7,10,new Submit(version,false,2));verifyNoInteractions(quota);
        assertThrows(BusinessException.class,()->service.submit(7,10,new Submit(version,true,1)));
        service.submit(7,10,new Submit(version,true,2));verify(quota).requireAiQuota(7L);verify(repository).retry(any());
        when(repository.find(10,version)).thenReturn(row("FAILED",3));
        assertThrows(BusinessException.class,()->service.submit(7,10,new Submit(version,true,3)));
    }
    @Test void rejectsOldVersionsAndEmptySourceBeforeCallingModelOrQuota() {
        assertThrows(BusinessException.class,()->service.submit(7,10,new Submit("b".repeat(64),false,0)));
        when(reading.read(7,10)).thenReturn(new ReadingDocument(null,version,"",null,false,"",List.of()));
        assertThrows(BusinessException.class,()->service.submit(7,10,new Submit(version,false,0)));
        verifyNoInteractions(quota);
    }
}
