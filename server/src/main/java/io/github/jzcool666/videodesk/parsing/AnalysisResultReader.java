// 阅读页通过此接口获取最近完成的分析及历史结果；CheckpointAnalysisResultReader 负责从实际存储中读取。
package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.dto.AgentState;

import java.time.LocalDateTime;
import java.util.List;

/** Read boundary for current and archived analyses of one media record. */
public interface AnalysisResultReader {
  record HistoryEntry(String id, String goal, LocalDateTime savedAt) {}
  AgentState latestCompleted(Long mediaId);
  List<HistoryEntry> history(long mediaId);
  String historicalMarkdown(long mediaId, String id);
}
