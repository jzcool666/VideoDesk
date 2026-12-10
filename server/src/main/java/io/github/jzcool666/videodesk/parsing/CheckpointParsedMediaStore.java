// 解析资料的读写适配层。save 要求调用方传入开始处理时看到的版本，以免耗时任务覆盖更新的资料。
package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.infrastructure.redis.RedisKeys;
import io.github.jzcool666.videodesk.analysis.AgentCheckpointService;
import io.github.jzcool666.videodesk.dto.TaskStage;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.mapper.AgentCheckpointMapper;
import io.github.jzcool666.videodesk.repository.AgentCheckpointRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Parsing adapter over the existing {@code agent_checkpoints} table.
 *
 * <p>The SQL key ({@code media:context}), the stage ({@code CONTEXT_COMPLETED}) and the stored
 * {@link VideoContext} JSON stay byte-compatible with previous releases, so legacy rows remain
 * readable. The only addition is an optimistic guard: the row is locked, its captured version is
 * compared, and the write is rejected when another worker changed the source in the meantime.
 */
@Component
public class CheckpointParsedMediaStore implements ParsedMediaStore {

  private static final String CONTEXT_CHECKPOINT = "media:context";
  private static final String STAGE_CHECKPOINT = "media:stage";
  private static final String CACHE_KEY_PREFIX = RedisKeys.key("agent:checkpoint:");

  private final AgentCheckpointService checkpoints;
  private final AgentCheckpointRepository repository;
  private final AgentCheckpointMapper mapper;
  private final ObjectMapper json;
  private final JdbcTemplate db;

  public CheckpointParsedMediaStore(
      AgentCheckpointService checkpoints,
      AgentCheckpointRepository repository,
      AgentCheckpointMapper mapper,
      ObjectMapper json,
      JdbcTemplate db) {
    this.checkpoints = checkpoints;
    this.repository = repository;
    this.mapper = mapper;
    this.json = json;
    this.db = db;
  }

  @Override
  public ParsedMedia read(Long mediaId) {
    if (mediaId == null) return null;
    String payload = mapper.findPayload(mediaId, CONTEXT_CHECKPOINT);
    if (payload == null) return null;
    try {
      return ParsedMedia.of(json.readValue(payload, VideoContext.class));
    } catch (Exception error) {
      throw new IllegalStateException("读取视频解析失败", error);
    }
  }

  @Override
  @Transactional
  public SaveOutcome save(Long mediaId, VideoContext context, String expectedSourceVersion) {
    if (mediaId == null) throw new IllegalArgumentException("mediaId is required");
    if (context == null) throw new IllegalArgumentException("context is required");
    if (db.queryForList("SELECT id FROM media_files WHERE id=? FOR UPDATE", Long.class, mediaId)
        .isEmpty()) return SaveOutcome.STALE;

    VideoContext stored = new VideoContext(context.source(), "", context.segments(), context.visualsParsed());
    String currentVersion = currentVersion(mediaId);
    // 例如任务开始时读到 A 版，转写结束时已变成 B 版。
    // 此时返回 STALE，让调用者处理冲突，避免把 A 版材料重新写回。
    if (!Objects.equals(currentVersion, expectedSourceVersion)) {
      // Another build/transcription finished after this caller captured its source.
      // Refuse to silently replace newer evidence, frames or timing.
      return SaveOutcome.STALE;
    }
    if (currentVersion != null && currentVersion.equals(SourceVersions.of(stored))
        && Objects.equals(read(mediaId).visualsParsed(), stored.visualsParsed())) {
      return SaveOutcome.UNCHANGED;
    }
    repository.write(
        mediaId,
        CONTEXT_CHECKPOINT,
        STAGE_CHECKPOINT,
        CACHE_KEY_PREFIX + mediaId,
        "context",
        TaskStage.CONTEXT_COMPLETED,
        stored);
    db.update(
        "UPDATE media_files SET transcript_text=? WHERE id=?", stored.transcriptText(), mediaId);
    return SaveOutcome.SAVED;
  }

  @Override
  public void delete(Long mediaId) {
    if (mediaId != null) checkpoints.deleteMedia(mediaId);
  }

  private String currentVersion(Long mediaId) {
    String payload = mapper.findPayloadForUpdate(mediaId, CONTEXT_CHECKPOINT);
    if (payload == null) return null;
    try {
      return SourceVersions.of(json.readValue(payload, VideoContext.class));
    } catch (Exception e) {
      // An unreadable legacy row is treated as a different source, never as an absent one.
      throw new IllegalStateException("读取视频解析版本失败", e);
    }
  }
}
