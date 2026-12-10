// runId 标识哪一次执行，elapsedMs 是服务端生成响应时的已用时。前端在两次通知之间继续更新显示。
package io.github.jzcool666.videodesk.dto;

/** Backend elapsed duration at response creation; clients advance it with a monotonic clock. */
public record TaskTiming(String runId, long startedAtMs, Long finishedAtMs, long elapsedMs) {}
