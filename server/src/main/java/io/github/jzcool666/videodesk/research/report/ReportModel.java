// 报告后台只依赖这个生成接口。
// Failure 携带能否重试的信息，让 Worker 区分暂时的调用故障和需要人工处理的失败。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

public interface ReportModel {
  Generated generate(Snapshot snapshot);

  class Failure extends RuntimeException {
    private final boolean retryable;

    public Failure(String message, boolean retryable) {
      super(message);
      this.retryable = retryable;
    }

    public boolean retryable() {
      return retryable;
    }
  }
}
