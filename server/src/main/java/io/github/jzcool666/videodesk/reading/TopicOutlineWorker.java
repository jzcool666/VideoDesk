// 让目录生成在后台执行。模型输出先过结构和引用校验，通过后才供阅读页显示。
package io.github.jzcool666.videodesk.reading;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class TopicOutlineWorker {
    private final TopicOutlineRepository repository;
    private final TopicOutlineModel model;
    private final TopicOutlineValidator validator;
    private final boolean enabled;
    private final ThreadPoolExecutor executor=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new SynchronousQueue<>(),r->{var t=new Thread(r,"reading-outline-worker");t.setDaemon(true);return t;},
            new ThreadPoolExecutor.AbortPolicy());
    public TopicOutlineWorker(TopicOutlineRepository repository,TopicOutlineModel model,TopicOutlineValidator validator,
            @Value("${reading.outline.worker-enabled:true}") boolean enabled) {
        this.repository=repository;this.model=model;this.validator=validator;this.enabled=enabled;
    }
    @Scheduled(fixedDelay=1000) public void tick() {
        if(!enabled || executor.getActiveCount()!=0)return;
        try{executor.execute(()->{var job=repository.claim();if(job!=null)process(job);});}
        catch(RejectedExecutionException ignored){/* Durable job remains queued. */}
    }
    public void process(TopicOutlineModels.Row row) {
        try {
            var snapshot=repository.snapshot(row);
            var result=model.generate(snapshot);
            repository.complete(row,validator.validate(snapshot,result.draft()),result);
        } catch(TopicOutlineModel.Failure failure) {repository.fail(row,failure.getMessage());}
        catch(IllegalArgumentException invalid) {repository.fail(row,"目录层级或来源引用无效，可重试");}
        catch(Exception unexpected) {repository.fail(row,"目录生成失败，可稍后重试");}
    }
    @PreDestroy public void close(){executor.shutdownNow();}
}
