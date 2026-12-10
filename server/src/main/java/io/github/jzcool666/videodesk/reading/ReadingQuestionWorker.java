// 读取已经排队的问题，取任务里的选区调用模型，校验答案再写回。阅读页轮询同一个任务便能看到结果。
package io.github.jzcool666.videodesk.reading;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ReadingQuestionWorker {
    private final ReadingQuestionRepository repository;
    private final ReadingQuestionModel model;
    private final ReadingQuestionValidator validator;
    private final boolean enabled;
    private final ThreadPoolExecutor executor=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new SynchronousQueue<>(),r->{var t=new Thread(r,"reading-question-worker");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    public ReadingQuestionWorker(ReadingQuestionRepository repository,ReadingQuestionModel model,ReadingQuestionValidator validator,
            @Value("${reading.questions.worker-enabled:true}") boolean enabled) {
        this.repository=repository;this.model=model;this.validator=validator;this.enabled=enabled;
    }
    @Scheduled(fixedDelay=1000) public void tick() {
        if(!enabled || executor.getActiveCount()!=0)return;
        try{executor.execute(()->{var job=repository.claim();if(job!=null)process(job);});}
        catch(RejectedExecutionException ignored){/* The durable request remains queued. */}
    }
    public void process(ReadingQuestionModels.Row row) {
        try {
            var selection=repository.snapshot(row);
            var result=model.answer(selection);
            repository.complete(row,validator.validate(selection,result.answer()),result);
        } catch(ReadingQuestionModel.Failure e){repository.fail(row,e.getMessage());}
        catch(IllegalArgumentException e){repository.fail(row,"回答的引文不在所选原文中，可手动重试");}
        catch(Exception e){repository.fail(row,"回答生成失败，可稍后手动重试");}
    }
    @PreDestroy public void close(){executor.shutdownNow();}
}
