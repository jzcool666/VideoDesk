package com.example.server.dto;

/** Backend elapsed duration at response creation; clients advance it with a monotonic clock. */
public record TaskTiming(String runId, long startedAtMs, Long finishedAtMs, long elapsedMs) {}
