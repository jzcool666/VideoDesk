// 管理索引状态和后台任务。
// 看 chunks 怎样在索引过期时仍返回可搜索的原文，再看 process 怎样为指定来源版本生成新索引。
package io.github.jzcool666.videodesk.retrieval;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.dto.VideoChunk;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.infrastructure.retrieval.QdrantVectorStore;
import io.github.jzcool666.videodesk.parsing.ParsedMedia;
import io.github.jzcool666.videodesk.parsing.ParsedMediaReader;
import io.github.jzcool666.videodesk.parsing.SourceVersions;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.concurrent.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MediaIndexService {
  public static final String CHUNKER = "five-minute-v1";
  private static final Logger log = LoggerFactory.getLogger(MediaIndexService.class);

  public record Job(long id, long media, String source, String token, String identity) {}

  public record View(
      String status,
      String sourceVersion,
      boolean keywordAvailable,
      boolean localVectorsAvailable,
      boolean remotePresent,
      String error) {}

  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final ParsedMediaReader parsed;
  private final VideoChunkingService chunker;
  private final EmbeddingIdentity identity;
  private final VersionedVectorIndex remote;
  private final ObjectMapper json;
  private final AiQuotaService quota;
  private final ScheduledExecutorService heartbeat =
      Executors.newSingleThreadScheduledExecutor(
          r -> {
            var t = new Thread(r, "index-lease");
            t.setDaemon(true);
            return t;
          });

  public MediaIndexService(
      JdbcTemplate db,
      PlatformTransactionManager manager,
      ParsedMediaReader parsed,
      VideoChunkingService chunker,
      EmbeddingIdentity identity,
      VersionedVectorIndex remote,
      ObjectMapper json,
      AiQuotaService quota) {
    this.db = db;
    this.tx = new TransactionTemplate(manager);
    this.parsed = parsed;
    this.chunker = chunker;
    this.identity = identity;
    this.remote = remote;
    this.json = json;
    this.quota = quota;
  }

  private Map<String, Object> state(long media) {
    var rows = db.queryForList("SELECT * FROM media_index_state WHERE media_id=?", media);
    return rows.isEmpty() ? Map.of() : rows.getFirst();
  }

  // 比较解析资料版本和向量模型身份。媒体 ID 相同只能说明是同一视频，无法说明先前生成的索引仍适用。
  private boolean matches(Map<String, Object> state, ParsedMedia source) {
    return source != null
        && Objects.equals(state.get("source_version"), source.sourceVersion())
        && CHUNKER.equals(state.get("chunker_version"))
        && identity.configId().equals(state.get("embedding_config_id"))
        && identity.model().equals(state.get("embedding_model"))
        && identity.revision().equals(state.get("embedding_revision"));
  }

  private List<VideoChunk> decode(Map<String, Object> state) {
    try {
      return state.get("chunks_json") == null
          ? List.of()
          : json.readValue(
              (String) state.get("chunks_json"), new TypeReference<List<VideoChunk>>() {});
    } catch (Exception e) {
      log.warn("index_chunks_unreadable");
      return List.of();
    }
  }

  public List<VideoChunk> chunks(long media, List<VideoContext.VideoSegment> segments) {
    var source = parsed.read(media);
    var state = state(media);
    if (matches(state, source)) {
      var chunks = decode(state);
      if (!chunks.isEmpty()
          && chunks.stream().flatMap(c -> c.rawSegments().stream()).toList().equals(segments))
        return chunks;
    }
    // No model identity means no vectors: ordinary reads never rebuild or pay for chunks.
    return segments.stream()
        .map(
            s ->
                new VideoChunk(
                    s.startMs(), s.endMs(), s.transcript(), List.of(), List.of(s), List.of()))
        .toList();
  }

  public List<QdrantVectorStore.VectorHit> search(long media, List<Double> vector, int limit) {
    var source = parsed.read(media);
    var state = state(media);
    if (!matches(state, source)
        || !(state.get("embedding_dimension") instanceof Number dimension)
        || dimension.intValue() != vector.size()) return List.of();
    try {
      return remote.search(media, source.sourceVersion(), identity.fingerprint(), vector, limit);
    } catch (RuntimeException e) {
      log.warn("index_search_fallback media={}", media);
      return List.of();
    }
  }

  public View view(long media) {
    var source = parsed.read(media);
    var state = state(media);
    boolean matching = matches(state, source);
    String status = state.isEmpty() ? "NOT_BUILT" : (String) state.get("status");
    boolean vectors = matching && !decode(state).isEmpty(), present = false;
    if (!state.isEmpty() && !matching) status = "STALE";
    // Queued jobs carry their own generation before any vectors exist in state.
    var active =
        db.queryForList(
            "SELECT"
                + " status,expected_source_version,result_embedding_config_id,result_embedding_model,result_embedding_revision"
                + " FROM media_index_jobs WHERE media_id=? AND status IN ('QUEUED','RUNNING') ORDER"
                + " BY id DESC LIMIT 1",
            media);
    if (source != null && !active.isEmpty()) {
      var job = active.getFirst();
      if (source.sourceVersion().equals(job.get("expected_source_version"))
          && identity.configId().equals(job.get("result_embedding_config_id"))
          && identity.model().equals(job.get("result_embedding_model"))
          && identity.revision().equals(job.get("result_embedding_revision")))
        status = (String) job.get("status");
    }
    if (matching && vectors && state.get("embedding_dimension") instanceof Number dimension) {
      try {
        present =
            remote.exists(
                media, source.sourceVersion(), identity.fingerprint(), dimension.intValue());
      } catch (RuntimeException e) {
        log.warn("index_presence_check_failed media={}", media);
      }
      if ("READY".equals(status) && !present) status = "STALE";
    }
    return new View(
        status,
        source == null ? null : source.sourceVersion(),
        source != null && source.hasSearchableText(),
        vectors,
        present,
        (String) state.get("last_error"));
  }

  public Map<String, Object> submit(long user, long media, String request, String version) {
    return tx.execute(
        status -> {
          if (db.queryForList(
                  "SELECT id FROM media_files WHERE id=? AND user_id=? FOR UPDATE",
                  Long.class,
                  media,
                  user)
              .isEmpty()) throw new BusinessException(ErrorCode.NOT_FOUND, "视频不存在");
          var source = parsed.read(media);
          if (source == null || !source.sourceVersion().equals(version))
            throw new BusinessException(ErrorCode.CONFLICT, "视频解析已变化，请重新读取索引状态");
          if (!source.hasSearchableText())
            throw new BusinessException(ErrorCode.UNPROCESSABLE, "没有可建立索引的原文");
          var previous =
              db.queryForList(
                  "SELECT * FROM media_index_jobs WHERE media_id=? AND request_id=?",
                  media,
                  request);
          if (!previous.isEmpty()) {
            var row = previous.getFirst();
            if (!version.equals(row.get("expected_source_version"))
                || !identity.configId().equals(row.get("result_embedding_config_id"))
                || !identity.model().equals(row.get("result_embedding_model"))
                || !identity.revision().equals(row.get("result_embedding_revision")))
              throw new BusinessException(ErrorCode.CONFLICT, "提交标识已用于其他版本");
            return summary(row);
          }
          var active =
              db.queryForList(
                  "SELECT * FROM media_index_jobs WHERE media_id=? AND status IN"
                      + " ('QUEUED','RUNNING') ORDER BY id DESC LIMIT 1",
                  media);
          if (!active.isEmpty()) {
            var row = active.getFirst();
            if (!version.equals(row.get("expected_source_version"))
                || !identity.configId().equals(row.get("result_embedding_config_id"))
                || !identity.model().equals(row.get("result_embedding_model"))
                || !identity.revision().equals(row.get("result_embedding_revision")))
              throw new BusinessException(ErrorCode.CONFLICT, "旧版本索引任务仍在处理，请稍后重试");
            return summary(row);
          }
          quota.requireAiQuota(user);
          db.update(
              "INSERT INTO"
                  + " media_index_jobs(media_id,request_id,expected_source_version,chunker_version,result_embedding_config_id,result_embedding_model,result_embedding_revision)"
                  + " VALUES(?,?,?,?,?,?,?)",
              media,
              request,
              version,
              CHUNKER,
              identity.configId(),
              identity.model(),
              identity.revision());
          db.update(
              "INSERT INTO media_index_state(media_id,source_version,chunker_version,status)"
                  + " VALUES(?,?,?,'QUEUED') ON DUPLICATE KEY UPDATE"
                  + " status='QUEUED',last_error=NULL",
              media,
              version,
              CHUNKER);
          return summary(
              db.queryForList(
                      "SELECT * FROM media_index_jobs WHERE media_id=? AND request_id=?",
                      media,
                      request)
                  .getFirst());
        });
  }

  private Map<String, Object> summary(Map<String, Object> row) {
    return Map.of("id", row.get("id"), "status", row.get("status"));
  }

  public Job claim() {
    int expired =
        db.update(
            "UPDATE media_index_jobs SET"
                + " status='FAILED',error_message='索引任务中断，可重新提交',lease_token=NULL,lease_until=NULL"
                + " WHERE status='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3)");
    if (expired > 0) log.warn("index_leases_expired count={}", expired);
    db.update(
        "UPDATE media_index_state s SET status='FAILED',last_error='索引任务中断，可重新提交' WHERE s.status IN"
            + " ('QUEUED','RUNNING') AND NOT EXISTS(SELECT 1 FROM media_index_jobs j WHERE"
            + " j.media_id=s.media_id AND j.status IN ('QUEUED','RUNNING'))");
    var rows =
        db.queryForList("SELECT * FROM media_index_jobs WHERE status='QUEUED' ORDER BY id LIMIT 1");
    if (rows.isEmpty()) return null;
    var row = rows.getFirst();
    String token = UUID.randomUUID().toString();
    long id = ((Number) row.get("id")).longValue();
    if (db.update(
            "UPDATE media_index_jobs SET"
                + " status='RUNNING',attempt_count=attempt_count+1,lease_token=?,lease_until=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL"
                + " 120 SECOND) WHERE id=? AND status='QUEUED'",
            token,
            id)
        != 1) return null;
    return new Job(
        id,
        ((Number) row.get("media_id")).longValue(),
        (String) row.get("expected_source_version"),
        token,
        SourceVersions.digest(
            row.get("result_embedding_config_id")
                + "\n"
                + row.get("result_embedding_model")
                + "\n"
                + row.get("result_embedding_revision")));
  }

  public void process(Job job) {
    var renewal =
        heartbeat.scheduleAtFixedRate(
            () -> {
              try {
                db.update(
                    "UPDATE media_index_jobs SET lease_until=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL"
                        + " 120 SECOND) WHERE id=? AND status='RUNNING' AND lease_token=? AND"
                        + " lease_until>=CURRENT_TIMESTAMP(3)",
                    job.id(),
                    job.token());
              } catch (RuntimeException e) {
                log.warn("index_lease_renew_failed job={}", job.id());
              }
            },
            30,
            30,
            TimeUnit.SECONDS);
    try {
      var source = parsed.read(job.media());
      if (source == null
          || !source.sourceVersion().equals(job.source())
          || !identity.fingerprint().equals(job.identity()))
        throw new IllegalStateException("Source or model changed");
      var state = state(job.media());
      var chunks = matches(state, source) ? decode(state) : List.<VideoChunk>of();
      if (chunks.isEmpty()) chunks = chunker.build(source.segments());
      if (chunks.isEmpty()) throw new IllegalArgumentException("No chunks");
      int dimension = chunks.getFirst().embedding().size();
      if (dimension == 0
          || chunks.stream()
              .anyMatch(
                  c ->
                      c.embedding().size() != dimension
                          || c.embedding().stream()
                              .anyMatch(v -> v == null || !Double.isFinite(v))))
        throw new IllegalStateException("Incomplete embeddings");
      String payload = json.writeValueAsString(chunks);
      // Persist valid local vectors before remote upload; an explicit repair can reuse them without
      // paying again.
      // 先保留已算出的分块与向量，再上传远端索引。后一步失败时，下一次显式修复可以复用这些中间结果。
      if (!publish(job, payload, dimension, "RUNNING", false)) return;
      boolean present = remote.replace(job.media(), job.source(), job.identity(), chunks);
      if (!present) throw new IllegalStateException("Remote index disabled");
      publish(job, payload, dimension, "READY", true);
    } catch (Exception error) {
      log.warn(
          "index_job_failed job={} media={} type={}",
          job.id(),
          job.media(),
          error.getClass().getSimpleName());
      tx.executeWithoutResult(
          status -> {
            if (!valid(job)) return;
            db.update(
                "UPDATE media_index_jobs SET"
                    + " status='FAILED',error_message='索引建立失败，可显式重新提交',lease_token=NULL,lease_until=NULL"
                    + " WHERE id=?",
                job.id());
            db.update(
                "UPDATE media_index_state SET"
                    + " status='FAILED',last_error='索引建立失败，可显式重新提交',remote_present=FALSE WHERE"
                    + " media_id=?",
                job.media());
          });
    } finally {
      renewal.cancel(false);
    }
  }

  private boolean valid(Job job) {
    if (db.queryForList("SELECT id FROM media_files WHERE id=? FOR UPDATE", Long.class, job.media())
        .isEmpty()) return false;
    return !db.queryForList(
            "SELECT id FROM media_index_jobs WHERE id=? AND status='RUNNING' AND lease_token=? AND"
                + " lease_until>=CURRENT_TIMESTAMP(3) FOR UPDATE",
            Long.class,
            job.id(),
            job.token())
        .isEmpty();
  }

  private boolean publish(Job job, String chunks, int dimension, String state, boolean present) {
    return Boolean.TRUE.equals(
        tx.execute(
            status -> {
              if (!valid(job)) return false;
              var source = parsed.read(job.media());
              if (source == null
                  || !source.sourceVersion().equals(job.source())
                  || !identity.fingerprint().equals(job.identity()))
                throw new IllegalStateException("Index generation changed");
              db.update(
                  "UPDATE media_index_state SET"
                      + " source_version=?,chunker_version=?,embedding_config_id=?,embedding_model=?,embedding_revision=?,embedding_dimension=?,chunks_json=?,status=?,remote_present=?,last_error=NULL"
                      + " WHERE media_id=?",
                  job.source(),
                  CHUNKER,
                  identity.configId(),
                  identity.model(),
                  identity.revision(),
                  dimension,
                  chunks,
                  state,
                  present,
                  job.media());
              if ("READY".equals(state))
                db.update(
                    "UPDATE media_index_jobs SET"
                        + " status='COMPLETED',result_embedding_dimension=?,remote_present=?,lease_token=NULL,lease_until=NULL"
                        + " WHERE id=?",
                    dimension,
                    present,
                    job.id());
              return true;
            }));
  }

  @jakarta.annotation.PreDestroy
  public void close() {
    heartbeat.shutdownNow();
  }
}
