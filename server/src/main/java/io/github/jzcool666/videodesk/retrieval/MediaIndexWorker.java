// 扫描待处理的索引任务，领取后调用 MediaIndexService.process。
// 每次执行以任务记录里的来源和模型身份为依据。
package io.github.jzcool666.videodesk.retrieval;

import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class MediaIndexWorker {
  private final MediaIndexService indexes;
  private final boolean enabled;
  private final ThreadPoolExecutor executor =
      new ThreadPoolExecutor(
          1,
          1,
          0,
          TimeUnit.SECONDS,
          new SynchronousQueue<>(),
          r -> {
            var t = new Thread(r, "media-index");
            t.setDaemon(true);
            return t;
          },
          new ThreadPoolExecutor.AbortPolicy());

  public MediaIndexWorker(
      MediaIndexService indexes, @Value("${index.worker-enabled:true}") boolean enabled) {
    this.indexes = indexes;
    this.enabled = enabled;
  }

  @Scheduled(fixedDelay = 1000)
  public void tick() {
    if (!enabled || executor.getActiveCount() > 0) return;
    try {
      executor.execute(
          () -> {
            var job = indexes.claim();
            if (job != null) indexes.process(job);
          });
    } catch (RejectedExecutionException ignored) {
    }
  }

  @jakarta.annotation.PreDestroy
  public void close() {
    executor.shutdownNow();
  }
}
