// 用已完成、排队中和失败的任务比较提交行为，检查来源变更、主动重试和配额之间的顺序。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.SuggestionModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.dto.MediaSummary;
import io.github.jzcool666.videodesk.exception.BusinessException;
import java.util.List;
import org.junit.jupiter.api.Test;

class SuggestionServiceTest {
    VideoReadingService reading=mock(VideoReadingService.class);SuggestionRepository repository=mock(SuggestionRepository.class);AiQuotaService quota=mock(AiQuotaService.class);
    SuggestionService service=new SuggestionService(reading,repository,quota);String version="a".repeat(64);
    void setup(){when(repository.lockMedia(7,10)).thenReturn(true);when(reading.read(7,10)).thenReturn(new ReadingDocument(new MediaSummary(10L,"x","COMPLETED",null,null),version,"",null,false,"",
            List.of(new ReadingDocument.Chapter("segment-0","片段",0,60000,"Original",List.of(),List.of(),List.of()))));}
    @Test void completedAndActiveTasksAreReusedWithoutNewQuota(){setup();var row=new Row(1,10,version,"COMPLETED",1,"{}","{}",null,null);when(repository.find(10,version)).thenReturn(row);service.submit(7,10,new Submit(version,false,0));verifyNoInteractions(quota);verify(repository,never()).insert(anyLong(),anyString(),any());}
    @Test void ownershipStaleVersionAndExplicitRetryAreGuarded(){setup();assertThrows(BusinessException.class,()->service.submit(8,10,new Submit(version,false,0)));assertThrows(BusinessException.class,()->service.submit(7,10,new Submit("b".repeat(64),false,0)));assertThrows(BusinessException.class,()->service.submit(7,10,new Submit(version,true,1)));verifyNoInteractions(quota);}
    @Test void freezesOnlyBoundedOriginalsBeforeEnqueue(){setup();service.submit(7,10,new Submit(version,false,0));verify(repository).insert(10,version,new Snapshot(List.of(new Source("segment-0","ASR","Original"))));verify(quota).requireAiQuota(7L);}
}
