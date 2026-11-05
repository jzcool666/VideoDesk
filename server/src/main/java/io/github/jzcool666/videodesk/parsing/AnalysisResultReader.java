package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.dto.AgentState;

/** Read boundary for the latest completed analysis result of one media record. */
public interface AnalysisResultReader {
    AgentState latestCompleted(Long mediaId);
}
