package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class ReportValidator {
  public void validate(Snapshot snapshot, Draft draft) {
    if (draft == null
        || !text(draft.title(), 160)
        || draft.sections() == null
        || draft.sections().isEmpty()
        || draft.sections().size() > 8
        || draft.limitations() == null
        || draft.limitations().size() > 12) bad();
    Set<Long> ids =
        snapshot.evidence().stream().map(e -> e.card().id()).collect(Collectors.toSet());
    int count = 0;
    for (var section : draft.sections()) {
      if (section == null
          || !text(section.heading(), 160)
          || section.claims() == null
          || section.claims().isEmpty()
          || section.claims().size() > 10) bad();
      for (var claim : section.claims()) {
        if (claim == null
            || !text(claim.text(), 2000)
            || claim.evidenceIds() == null
            || claim.evidenceIds().isEmpty()
            || claim.evidenceIds().size() > 20
            || !ids.containsAll(claim.evidenceIds())
            || claim.evidenceIds().stream().distinct().count() != claim.evidenceIds().size()) bad();
        count++;
      }
    }
    if (count > 30 || draft.limitations().stream().anyMatch(s -> !text(s, 1000))) bad();
  }

  private boolean text(String value, int max) {
    return value != null && !value.isBlank() && value.length() <= max;
  }

  private void bad() {
    throw new IllegalArgumentException("模型报告的结构或证据引用无效，请核对后重试");
  }
}
