// 让模拟模型引用选区外的文字，检查后台校验会拦住它，并记录失败而非保存错误答案。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.ReadingQuestionModels.*;
import static org.mockito.Mockito.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReadingQuestionWorkerTest {
    @Test void rejectsOutOfScopeCitationsBeforeCommittingAndDoesNotAutomaticallyRetry(){
        var repository=mock(ReadingQuestionRepository.class);var model=mock(ReadingQuestionModel.class);
        var row=new Row(1,10,"r","v","RUNNING",1,"{}",null,null,"token");
        var source=new Snapshot("v","segment-0",0,60000,"ASR","original","What?");
        when(repository.snapshot(row)).thenReturn(source);
        when(model.answer(source)).thenReturn(new Generated(new Answer("answer",false,List.of(new Citation("another video's text"))),"model",1,1));
        try(var worker=new WorkerClose(new ReadingQuestionWorker(repository,model,new ReadingQuestionValidator(),false))){worker.value.process(row);}
        verify(repository,never()).complete(any(),any(),any());verify(repository).fail(eq(row),contains("引文"));verify(model,times(1)).answer(source);
    }
    private record WorkerClose(ReadingQuestionWorker value) implements AutoCloseable {public void close(){value.close();}}
}
