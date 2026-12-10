// 定时寻找排队任务，空闲时在后台线程调用 jobs.claim 和 jobs.process。
// 这样 HTTP 请求可以在转写完成前返回。
package io.github.jzcool666.videodesk.parsing;

import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class TranscriptionWorker {
  private final TranscriptionJobs jobs;
  private final boolean enabled;
  private final ThreadPoolExecutor executor =
      new ThreadPoolExecutor(
          1,
          1,
          0,
          TimeUnit.SECONDS,
          new SynchronousQueue<>(),
          r -> {
            var t = new Thread(r, "media-transcription");
            t.setDaemon(true);
            return t;
          },
          new ThreadPoolExecutor.AbortPolicy());

  public TranscriptionWorker(
      TranscriptionJobs jobs, @Value("${transcription.worker-enabled:true}") boolean enabled) {
    this.jobs = jobs;
    this.enabled = enabled;
  }

  @Scheduled(fixedDelay = 1000)
  public void tick() {
    if (!enabled || executor.getActiveCount() > 0) return;
    try {
      executor.execute(
          () -> {
            var job = jobs.claim();
            if (job != null) jobs.process(job);
          });
    } catch (RejectedExecutionException ignored) {
    }
  }

  @jakarta.annotation.PreDestroy
  public void close() {
    executor.shutdownNow();
  }
}
