// 通过实际数据库记录验证同一轮分析的计时。对照 begin、finish 和重复读取，看哪些值应该稳定。
package io.github.jzcool666.videodesk.analysis;


import io.github.jzcool666.videodesk.dto.AnalysisMode;
import org.springframework.jdbc.core.JdbcTemplate;

public final class AnalysisTimingDatabaseChecks {
  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
    System.out.println("PASS " + message);
  }

  public static void run(JdbcTemplate db, long media) {
    var timing = new AnalysisTaskTimingService(db);
    String goal = "timing fixture";
    check(
        timing.current(media, goal, AnalysisMode.GENERAL) == null,
        "legacy task timing remains unknown rather than invented");
    var first = timing.begin(media, goal, AnalysisMode.GENERAL);
    db.update(
        "UPDATE analysis_task_timing SET started_at_ms=? WHERE media_id=?",
        System.currentTimeMillis() - 90000,
        media);
    var restored = new AnalysisTaskTimingService(db).current(media, goal, AnalysisMode.GENERAL);
    check(
        restored.runId().equals(first.runId()) && restored.elapsedMs() >= 90000,
        "new service instance restores persisted elapsed time");
    check(
        timing.current(media, goal, AnalysisMode.LEARNING) == null,
        "different analysis modes never share timing");
    timing.finish(media, goal, AnalysisMode.GENERAL);
    var finished = timing.current(media, goal, AnalysisMode.GENERAL);
    timing.finish(media, goal, AnalysisMode.GENERAL);
    check(
        finished
            .finishedAtMs()
            .equals(timing.current(media, goal, AnalysisMode.GENERAL).finishedAtMs()),
        "terminal timestamp is written once");
    var next = timing.begin(media, goal, AnalysisMode.GENERAL);
    check(
        !next.runId().equals(first.runId())
            && timing.current(media, goal, AnalysisMode.GENERAL).elapsedMs() < 5000,
        "explicit new submission starts a new clock");
    timing.rollbackSubmission(media, goal, AnalysisMode.GENERAL, next);
    check(
        timing.current(media, goal, AnalysisMode.GENERAL).runId().equals(first.runId()),
        "failed delivery restores the previous run timing");
    var stale = timing.begin(media, goal, AnalysisMode.GENERAL);
    var latest = timing.begin(media, goal, AnalysisMode.GENERAL);
    timing.rollbackSubmission(media, goal, AnalysisMode.GENERAL, stale);
    check(
        timing.current(media, goal, AnalysisMode.GENERAL).runId().equals(latest.runId()),
        "stale delivery rollback cannot overwrite a newer timing record");
  }
}
