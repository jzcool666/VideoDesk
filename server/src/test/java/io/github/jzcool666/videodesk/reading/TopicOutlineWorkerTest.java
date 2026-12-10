// 即使模型返回内容也要先验证目录再保存；失败分支展示任务重试由谁决定。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.TopicOutlineModels.*;
import static org.mockito.Mockito.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class TopicOutlineWorkerTest {
    @Test void validatesBeforeSavingAndDoesNotAutomaticallyRetryPaidFailures() {
        var repository=mock(TopicOutlineRepository.class);var model=mock(TopicOutlineModel.class);
        var validator=new TopicOutlineValidator();var worker=new TopicOutlineWorker(repository,model,validator,false);
        var row=new Row(1,10,"version","RUNNING",1,"{}",null,null,"lease");
        var snapshot=new Snapshot(List.of(new Source("s0",0,60000,"original",List.of())));
        when(repository.snapshot(row)).thenReturn(snapshot);
        when(model.generate(snapshot)).thenReturn(new Generated(new Draft(List.of(new Topic("Invalid",List.of("invented"),List.of()))),"model",1,1));
        worker.process(row);verify(repository).fail(eq(row),contains("来源"));verify(repository,never()).complete(any(),any(),any());
        reset(model);when(model.generate(snapshot)).thenThrow(new TopicOutlineModel.Failure("busy"));
        worker.process(row);verify(model,times(1)).generate(snapshot);verify(repository).fail(row,"busy");worker.close();
    }
}
