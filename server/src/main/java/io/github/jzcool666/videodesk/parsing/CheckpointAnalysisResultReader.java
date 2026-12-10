// 把检查点和历史记录转换成阅读页需要的分析结果。调用方可以用摘要标识取回特定历史版本的 Markdown。
package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.dto.AgentState;
import io.github.jzcool666.videodesk.mapper.AgentCheckpointMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.NoSuchElementException;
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
  public List<HistoryEntry> history(long mediaId) {
    return mapper.history(mediaId);
  }

  @Override
  public String historicalMarkdown(long mediaId, String id) {
    String payload = mapper.findPayload(mediaId, "history:" + id);
    if (payload == null) throw new NoSuchElementException("历史分析不存在");
    try {
      return json.readValue(payload, AgentState.class).result().toMarkdown();
    } catch (IOException e) {
      throw new IllegalStateException("历史分析无法读取", e);
    }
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
