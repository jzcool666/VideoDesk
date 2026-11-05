// Never derive task age from panel-open time or the browser's wall clock.
export function receiveTaskTiming(timing, previous = null, now = performance.now()) {
  if (!timing || typeof timing.runId !== 'string' || !timing.runId
    || !Number.isFinite(timing.startedAtMs) || timing.startedAtMs <= 0
    || !Number.isFinite(timing.elapsedMs) || timing.elapsedMs < 0) return previous
  const finished = Number.isFinite(timing.finishedAtMs)
  const previousElapsed = previous?.runId === timing.runId ? taskElapsedMs(previous, now) : 0
  return { runId: timing.runId,
    elapsedMs: finished ? timing.elapsedMs : Math.max(timing.elapsedMs, previousElapsed),
    receivedAt: now, finished }
}

export function taskElapsedMs(clock, now = performance.now()) {
  if (!clock) return null
  return clock.elapsedMs + (clock.finished ? 0 : Math.max(0, now - clock.receivedAt))
}
