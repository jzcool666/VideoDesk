// 后台领取推荐任务，读快照、调用模型并校验返回的条目。完成或失败都记录在任务上，网页可以稍后查询。
package io.github.jzcool666.videodesk.reading;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SuggestionWorker {
    private final SuggestionRepository repository;
    private final SuggestionModel model;
    private final SuggestionValidator validator;
    private final boolean enabled;
    private final ThreadPoolExecutor executor=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new SynchronousQueue<>(),r->{var t=new Thread(r,"reading-suggestions-worker");t.setDaemon(true);return t;},
            new ThreadPoolExecutor.AbortPolicy());
    public SuggestionWorker(SuggestionRepository repository,SuggestionModel model,SuggestionValidator validator,
            @Value("${reading.suggestions.worker-enabled:true}") boolean enabled) {
        this.repository=repository;this.model=model;this.validator=validator;this.enabled=enabled;
    }
    @Scheduled(fixedDelay=1000) public void tick() {
        if(!enabled || executor.getActiveCount()!=0)return;
        try{executor.execute(()->{var job=repository.claim();if(job!=null)process(job);});}
        catch(RejectedExecutionException ignored){/* Durable job remains queued. */}
    }
    public void process(SuggestionModels.Row row) {
        try {
            var snapshot=repository.snapshot(row);
            var result=model.generate(snapshot);
            repository.complete(row,validator.validate(snapshot,result.draft()),result);
        } catch(SuggestionModel.Failure failure) {repository.fail(row,failure.getMessage());}
        catch(IllegalArgumentException invalid) {repository.fail(row,"推荐问题或来源引用无效，可重试");}
        catch(Exception unexpected) {repository.fail(row,"推荐问题生成失败，可稍后重试");}
    }
    @PreDestroy public void close(){executor.shutdownNow();}
}
