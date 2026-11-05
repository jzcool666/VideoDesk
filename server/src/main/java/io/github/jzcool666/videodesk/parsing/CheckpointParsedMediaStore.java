package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.utils.RedisKeys;
import io.github.jzcool666.videodesk.dto.TaskStage;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.mapper.AgentCheckpointMapper;
import io.github.jzcool666.videodesk.repository.AgentCheckpointRepository;
import io.github.jzcool666.videodesk.service.AgentCheckpointService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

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

    public CheckpointParsedMediaStore(AgentCheckpointService checkpoints,
                                      AgentCheckpointRepository repository,
                                      AgentCheckpointMapper mapper,
                                      ObjectMapper json) {
        this.checkpoints = checkpoints;
        this.repository = repository;
        this.mapper = mapper;
        this.json = json;
    }

    @Override
    public ParsedMedia read(Long mediaId) {
        if (mediaId == null) return null;
        return ParsedMedia.of(checkpoints.loadContext(mediaId));
    }

    @Override
    @Transactional
    public SaveOutcome save(Long mediaId, VideoContext context, String expectedSourceVersion) {
        if (mediaId == null) throw new IllegalArgumentException("mediaId is required");
        if (context == null) throw new IllegalArgumentException("context is required");

        VideoContext stored = new VideoContext(context.source(), "", context.segments());
        String currentVersion = currentVersion(mediaId);
        if (!Objects.equals(currentVersion, expectedSourceVersion)) {
            // Another build/transcription finished after this caller captured its source.
            // Refuse to silently replace newer evidence, frames or timing.
            return SaveOutcome.STALE;
        }
        if (currentVersion != null && currentVersion.equals(SourceVersions.of(stored))) {
            return SaveOutcome.UNCHANGED;
        }
        repository.write(mediaId, CONTEXT_CHECKPOINT, STAGE_CHECKPOINT,
                CACHE_KEY_PREFIX + mediaId, "context", TaskStage.CONTEXT_COMPLETED, stored);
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
