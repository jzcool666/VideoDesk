// 报告里的编号要求 JSON 整数。这里在反序列化阶段拒绝小数，防止错误的引用被自动截成某张真实卡的 ID。
package io.github.jzcool666.videodesk.research.report;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import java.io.IOException;

/** Do not silently truncate citation IDs or optimistic revision numbers. */
public class ReportIdDeserializer extends JsonDeserializer<Long> {
  @Override
  public Long deserialize(JsonParser parser, DeserializationContext context) throws IOException {
    if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT))
      return (Long) context.handleUnexpectedToken(Long.class, parser);
    return parser.getLongValue();
  }
}
