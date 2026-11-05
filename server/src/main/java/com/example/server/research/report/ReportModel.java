package com.example.server.research.report;

import static com.example.server.research.report.ReportModels.*;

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
