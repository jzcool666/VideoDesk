package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
public class ReportWorker {
  private final ReportRepository reports;
  private final ReportModel model;
  private final ReportValidator validator;
  private final boolean enabled;
  private final ThreadPoolExecutor executor =
      new ThreadPoolExecutor(
          1,
          1,
          0,
          TimeUnit.SECONDS,
          new SynchronousQueue<>(),
          r -> {
            var t = new Thread(r, "research-report-worker");
            t.setDaemon(true);
            return t;
          },
          new ThreadPoolExecutor.AbortPolicy());

  public ReportWorker(
      ReportRepository reports,
      ReportModel model,
      ReportValidator validator,
      @Value("${research.reports.worker-enabled:true}") boolean enabled) {
    this.reports = reports;
    this.model = model;
    this.validator = validator;
    this.enabled = enabled;
  }

  @Scheduled(fixedDelay = 1000)
  public void tick() {
    if (!enabled || executor.getActiveCount() != 0) return;
    try {
      executor.execute(
          () -> {
            Job job = reports.claim();
            if (job != null) process(job);
          });
    } catch (RejectedExecutionException ignored) {
      /* Next scan retains the durable queue. */
    }
  }

  public void process(Job job) {
    try {
      Snapshot snapshot = reports.read(job.snapshot(), Snapshot.class);
      Generated result = model.generate(snapshot);
      validator.validate(snapshot, result.draft());
      reports.complete(job, result);
    } catch (ReportModel.Failure failure) {
      reports.fail(job, failure.getMessage(), failure.retryable());
    } catch (IllegalArgumentException invalid) {
      reports.fail(job, "模型报告的结构或证据引用无效，请核对后重试", false);
    } catch (Exception unexpected) {
      reports.fail(job, "报告生成暂时失败，可稍后重试", true);
    }
  }

  @PreDestroy
  public void close() {
    executor.shutdownNow();
  }
}
