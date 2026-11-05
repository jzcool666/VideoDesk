package com.example.server.parsing;

import com.example.server.dto.AgentState;

/** Read boundary for the latest completed analysis result of one media record. */
public interface AnalysisResultReader {
    AgentState latestCompleted(Long mediaId);
}
