// 从 queue、claim、process 三个入口读：先在数据库排队，由工作线程领取和续租，处理完再校验租约及来源版本并提交结果。
package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.dto.TaskStage;
import io.github.jzcool666.videodesk.dto.TaskStatus;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.entity.MediaFile;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.infrastructure.events.TaskEventService;
import io.github.jzcool666.videodesk.media.MediaService;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Persistent, manually retried transcription/reparse jobs. External calls are outside transactions.
 */
@Service
public class TranscriptionJobs implements AutoCloseable {
  private static final Logger log = LoggerFactory.getLogger(TranscriptionJobs.class);

  public record Job(long id, long media, String kind, int attempt, String token) {}

  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final MediaService media;
  private final ParsedMediaStore parsed;
  private final SegmentedTranscriptionService asr;
  private final VideoContextService video;
  private final TaskEventService events;
  private final ScheduledExecutorService heartbeat =
      Executors.newSingleThreadScheduledExecutor(
          r -> {
            var t = new Thread(r, "transcription-lease");
            t.setDaemon(true);
            return t;
          });

  public TranscriptionJobs(
      JdbcTemplate db,
      PlatformTransactionManager manager,
      MediaService media,
      ParsedMediaStore parsed,
      SegmentedTranscriptionService asr,
      VideoContextService video,
      TaskEventService events) {
    this.db = db;
    this.tx = new TransactionTemplate(manager);
    this.media = media;
    this.parsed = parsed;
    this.asr = asr;
    this.video = video;
    this.events = events;
  }

  public boolean queue(long id, String kind) {
    return queue(id, kind, () -> {});
  }

  public boolean queue(long id, String kind, Runnable admission) {
    if (!Set.of("TRANSCRIBE", "REPARSE").contains(kind))
      throw new IllegalArgumentException("Invalid task kind");
    return Boolean.TRUE.equals(
        tx.execute(
            status -> {
              if (db.queryForList(
                      "SELECT id FROM media_files WHERE id=? FOR UPDATE", Long.class, id)
                  .isEmpty()) return false;
              if (db.queryForObject(
                      "SELECT COUNT(*) FROM transcription_jobs WHERE media_id=? AND status IN"
                          + " ('QUEUED','RUNNING')",
                      Long.class,
                      id)
                  > 0) return false;
              var rows =
                  db.queryForList(
                      "SELECT id,status,attempt_count FROM transcription_jobs WHERE media_id=? AND"
                          + " kind=? ORDER BY id DESC LIMIT 1",
                      id,
                      kind);
              if (!rows.isEmpty()) {
                var row = rows.getFirst();
                String state = (String) row.get("status");
                if (Set.of("QUEUED", "RUNNING").contains(state)) return false;
                if ("FAILED".equals(state)) {
                  if (((Number) row.get("attempt_count")).intValue() >= 3)
                    throw new BusinessException(ErrorCode.CONFLICT, "已达到3次尝试上限");
                  admission.run();
                  db.update(
                      "UPDATE transcription_jobs SET"
                          + " status='QUEUED',attempt_count=attempt_count+1,error_message=NULL,lease_token=NULL,lease_until=NULL"
                          + " WHERE id=?",
                      row.get("id"));
                  return true;
                }
              }
              admission.run();
              db.update("INSERT INTO transcription_jobs(media_id,kind) VALUES(?,?)", id, kind);
              return true;
            }));
  }

  public Job claim() {
    int expired =
        db.update(
            "UPDATE transcription_jobs SET"
                + " status='FAILED',error_message='任务执行中断，请手动重试',lease_token=NULL,lease_until=NULL"
                + " WHERE status='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3)");
    if (expired > 0) log.warn("transcription_leases_expired count={}", expired);
    var rows =
        db.query(
            "SELECT id,media_id,kind,attempt_count FROM transcription_jobs WHERE status='QUEUED'"
                + " ORDER BY id LIMIT 1",
            (r, n) ->
                new Job(
                    r.getLong(1),
                    r.getLong(2),
                    r.getString(3),
                    r.getInt(4),
                    UUID.randomUUID().toString()));
    if (rows.isEmpty()) return null;
    var job = rows.getFirst();
    return db.update(
                "UPDATE transcription_jobs SET"
                    + " status='RUNNING',lease_token=?,lease_until=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL"
                    + " 120 SECOND) WHERE id=? AND status='QUEUED'",
                job.token(),
                job.id())
            == 1
        ? job
        : null;
  }

  public void renew(Job job) {
    db.update(
        "UPDATE transcription_jobs SET lease_until=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL 120"
            + " SECOND) WHERE id=? AND status='RUNNING' AND lease_token=? AND"
            + " lease_until>=CURRENT_TIMESTAMP(3)",
        job.id(),
        job.token());
  }

  public void process(Job job) {
    ScheduledFuture<?> renewal =
        heartbeat.scheduleAtFixedRate(
            () -> {
              try {
                renew(job);
              } catch (RuntimeException e) {
                log.warn("transcription_lease_renew_failed job={}", job.id());
              }
            },
            30,
            30,
            TimeUnit.SECONDS);
    VideoContext result = null;
    boolean published = false;
    try {
      var existing = parsed.read(job.media());
      var owner =
          db.queryForObject("SELECT user_id FROM media_files WHERE id=?", Long.class, job.media());
      var file = media.requireOwnedMedia(job.media(), owner);
      publish(job.media(), TaskStatus.of(TaskStatus.State.PROCESSING, "正在提取视频资料"), TaskStage.ASR);
      if ("REPARSE".equals(job.kind())) result = video.reparse(file.getFilePath());
      else {
        Path directory = Files.createTempDirectory("videodesk-asr-");
        try {
          // 每条语音识别结果带有文字和时间区间。withTranscript 把它们并入已有片段，后续检索和回看共用这些时间坐标。
          var cues = asr.transcribeOnce(media.readableSource(file.getFilePath()), directory, null);
          if (cues.isEmpty()) throw new IllegalArgumentException("没有识别到可用语音");
          result =
              new VideoContext(
                  file.getFilePath(),
                  "",
                  ParsedMediaAssembler.withTranscript(
                      existing == null ? List.of() : existing.segments(), cues),
                  existing == null ? Boolean.FALSE : existing.visualsParsed());
        } finally {
          deleteTemporary(directory);
        }
      }
      var ready = result;
      published =
          Boolean.TRUE.equals(
              tx.execute(
                  status -> {
                    // Parent lock orders deletion and parse writes consistently.
                    if (db.queryForList(
                            "SELECT id FROM media_files WHERE id=? FOR UPDATE",
                            Long.class,
                            job.media())
                        .isEmpty()) return false;
                    // 转写期间视频可能被删除，任务也可能已失去租约。提交前重新确认归属，并用开始处理时的来源版本防止旧结果覆盖新解析。
                    if (!validForUpdate(job)) return false;
                    var outcome =
                        parsed.save(
                            job.media(), ready, existing == null ? null : existing.sourceVersion());
                    if (outcome == ParsedMediaStore.SaveOutcome.STALE)
                      throw new BusinessException(ErrorCode.CONFLICT, "解析在处理期间已变化，请重试");
                    int updated =
                        db.update(
                            "UPDATE transcription_jobs SET"
                                + " status='COMPLETED',result_source_version=?,lease_token=NULL,lease_until=NULL,error_message=NULL"
                                + " WHERE id=? AND status='RUNNING' AND lease_token=? AND"
                                + " lease_until>=CURRENT_TIMESTAMP(3)",
                            SourceVersions.of(ready),
                            job.id(),
                            job.token());
                    if (updated != 1)
                      throw new IllegalStateException("Transcription lease expired before commit");
                    return true;
                  }));
      if (published) {
        media.invalidateUserList(file.getUserId());
        publish(job.media(), TaskStatus.completed(result.transcriptText()), TaskStage.COMPLETED);
      }
    } catch (Exception error) {
      log.warn(
          "transcription_job_failed job={} media={} type={}",
          job.id(),
          job.media(),
          error.getClass().getSimpleName());
      fail(job, "视频处理失败或资料已更新，请手动重试");
    } finally {
      renewal.cancel(false);
      if (!published && result != null && "REPARSE".equals(job.kind()))
        video.deleteEvidenceFrames(result);
    }
  }

  public boolean validForUpdate(Job job) {
    return !db.queryForList(
            "SELECT id FROM transcription_jobs WHERE id=? AND status='RUNNING' AND lease_token=?"
                + " AND lease_until>=CURRENT_TIMESTAMP(3) FOR UPDATE",
            Long.class,
            job.id(),
            job.token())
        .isEmpty();
  }

  public void fail(Job job, String reason) {
    if (db.update(
            "UPDATE transcription_jobs SET"
                + " status='FAILED',error_message=?,lease_token=NULL,lease_until=NULL WHERE id=?"
                + " AND status='RUNNING' AND lease_token=?",
            reason,
            job.id(),
            job.token())
        == 1)
      publish(job.media(), TaskStatus.of(TaskStatus.State.FAILED, reason), TaskStage.FAILED);
  }

  public record ProcessingView(String kind, String state, String message, String sourceVersion) {}

  public ProcessingView latestProcessing(long mediaId) {
    return db.query("""
        SELECT kind,status,error_message,result_source_version FROM transcription_jobs
        WHERE media_id=? ORDER BY id DESC LIMIT 1
        """,(row,n)->new ProcessingView(row.getString("kind"),row.getString("status"),
            row.getString("error_message"),row.getString("result_source_version")),mediaId)
        .stream().findFirst().orElse(new ProcessingView(null,"NOT_STARTED",null,null));
  }

  public TaskStatus status(MediaFile file) {
    var rows =
        db.queryForList(
            "SELECT status,error_message FROM transcription_jobs WHERE media_id=? ORDER BY id DESC"
                + " LIMIT 1",
            file.getId());
    if (rows.isEmpty())
      return file.getTranscriptText() != null && !file.getTranscriptText().isBlank()
          ? TaskStatus.completed(file.getTranscriptText())
          : TaskStatus.of(TaskStatus.State.NOT_STARTED, "尚未提交文字提取任务");
    var row = rows.getFirst();
    String state = (String) row.get("status");
    if ("COMPLETED".equals(state)) return TaskStatus.completed(file.getTranscriptText());
    return TaskStatus.of(
        "RUNNING".equals(state) ? TaskStatus.State.PROCESSING : TaskStatus.State.valueOf(state),
        "FAILED".equals(state) ? (String) row.get("error_message") : "文字提取任务处理中");
  }

  private void publish(long id, TaskStatus state, TaskStage stage) {
    try {
      events.publishTranscription(id, state, stage);
    } catch (RuntimeException e) {
      log.warn("transcription_event_failed media={}", id);
    }
  }

  private static void deleteTemporary(Path directory) throws java.io.IOException {
    try (var paths = Files.walk(directory)) {
      for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
    }
  }

  @jakarta.annotation.PreDestroy
  public void close() {
    heartbeat.shutdownNow();
  }
}
