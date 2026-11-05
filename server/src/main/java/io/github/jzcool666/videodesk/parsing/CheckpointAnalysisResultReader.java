package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.dto.AgentState;
import io.github.jzcool666.videodesk.mapper.AgentCheckpointMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads the newest completed Agent result without exposing the checkpoint table shape to
 * reading/research services. Unreadable legacy rows degrade to "no structured analysis".
 */
@Component
public class CheckpointAnalysisResultReader implements AnalysisResultReader {

    private static final Logger log = LoggerFactory.getLogger(CheckpointAnalysisResultReader.class);

    private final AgentCheckpointMapper mapper;
    private final ObjectMapper json;

    public CheckpointAnalysisResultReader(AgentCheckpointMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    @Override
    public AgentState latestCompleted(Long mediaId) {
        String payload = mapper.latestCompletedResult(mediaId);
        if (payload == null) return null;
        try {
            return json.readValue(payload, AgentState.class);
        } catch (Exception e) {
            log.warn("reading_legacy_result_unreadable mediaId={}", mediaId);
            return null;
        }
    }
}
