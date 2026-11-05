package io.github.jzcool666.videodesk.service;

import io.github.jzcool666.videodesk.dto.AnalysisMode;
import io.github.jzcool666.videodesk.dto.TaskTiming;
import io.github.jzcool666.videodesk.utils.AnalysisTaskKeys;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnalysisTaskTimingService {
  private static final Logger log = LoggerFactory.getLogger(AnalysisTaskTimingService.class);
  private final JdbcTemplate db;

  public AnalysisTaskTimingService(JdbcTemplate db) {
    this.db = db;
  }

  public record Started(String runId, TaskTiming previous) {}

  @Transactional
  public Started begin(long mediaId, String goal, AnalysisMode mode) {
    String digest = AnalysisTaskKeys.goalDigest(goal, mode);
    TaskTiming previous = lookup(mediaId, digest);
    String run = UUID.randomUUID().toString();
    db.update(
        "INSERT INTO analysis_task_timing(media_id,goal_digest,run_id,started_at_ms,finished_at_ms)"
            + " VALUES(?,?,?,?,NULL) ON DUPLICATE KEY UPDATE"
            + " run_id=VALUES(run_id),started_at_ms=VALUES(started_at_ms),finished_at_ms=NULL",
        mediaId,
        digest,
        run,
        System.currentTimeMillis());
    return new Started(run, previous);
  }

  public void rollbackSubmission(long mediaId, String goal, AnalysisMode mode, Started started) {
    if (started == null) return;
    String digest = AnalysisTaskKeys.goalDigest(goal, mode);
    TaskTiming old = started.previous();
    if (old == null)
      db.update(
          "DELETE FROM analysis_task_timing WHERE media_id=? AND goal_digest=? AND run_id=?",
          mediaId,
          digest,
          started.runId());
    else
      db.update(
          "UPDATE analysis_task_timing SET run_id=?,started_at_ms=?,finished_at_ms=? WHERE"
              + " media_id=? AND goal_digest=? AND run_id=?",
          old.runId(),
          old.startedAtMs(),
          old.finishedAtMs(),
          mediaId,
          digest,
          started.runId());
  }

  public void finish(long mediaId, String goal, AnalysisMode mode) {
    try {
      db.update(
          "UPDATE analysis_task_timing SET finished_at_ms=? WHERE media_id=? AND goal_digest=? AND"
              + " finished_at_ms IS NULL",
          System.currentTimeMillis(),
          mediaId,
          AnalysisTaskKeys.goalDigest(goal, mode));
    } catch (org.springframework.dao.DataAccessException failure) {
      log.warn("analysis_timing_finish_unavailable mediaId={}", mediaId);
    }
  }

  public TaskTiming current(long mediaId, String goal, AnalysisMode mode) {
    try {
      return lookup(mediaId, AnalysisTaskKeys.goalDigest(goal, mode));
    } catch (org.springframework.dao.DataAccessException failure) {
      log.warn("analysis_timing_read_unavailable mediaId={}", mediaId);
      return null;
    }
  }

  private TaskTiming lookup(long mediaId, String digest) {
    return db
        .query(
            "SELECT run_id,started_at_ms,finished_at_ms FROM analysis_task_timing WHERE media_id=?"
                + " AND goal_digest=?",
            (r, n) -> {
              long start = r.getLong("started_at_ms");
              Long end = (Long) r.getObject("finished_at_ms");
              return new TaskTiming(
                  r.getString("run_id"),
                  start,
                  end,
                  Math.max(0, (end == null ? System.currentTimeMillis() : end) - start));
            },
            mediaId,
            digest)
        .stream()
        .findFirst()
        .orElse(null);
  }
}
