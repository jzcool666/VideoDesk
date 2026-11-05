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
