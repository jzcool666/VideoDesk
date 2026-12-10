// 重开面板、自动重试和新建任务时观察计时。测试通过 runId 区分该延续的时钟与新的一轮。
import test from 'node:test'
import assert from 'node:assert/strict'
import { receiveTaskTiming, taskElapsedMs } from './taskElapsed.js'
const timing = (elapsedMs, extra = {}) => ({ runId: 'run-a', startedAtMs: 1700000000000, finishedAtMs: null, elapsedMs, ...extra })

test('reopening and reloading use server task age rather than panel lifetime', () => {
  const opened = receiveTaskTiming(timing(90000), null, 1000)
  assert.equal(taskElapsedMs(opened, 4000), 93000)
  const reopened = receiveTaskTiming(timing(120000), null, 8000)
  assert.equal(taskElapsedMs(reopened, 9000), 121000)
})
test('stages and automatic retries do not reset the same run clock', () => {
  const first = receiveTaskTiming(timing(90000), null, 1000)
  const delayedEvent = receiveTaskTiming(timing(91000), first, 4000)
  assert.equal(taskElapsedMs(delayedEvent, 5000), 94000)
})
test('a newly submitted run gets a new elapsed clock and completed clocks freeze', () => {
  const old = receiveTaskTiming(timing(90000), null, 1000)
  const fresh = receiveTaskTiming(timing(0, { runId: 'run-b', startedAtMs: 1700000100000 }), old, 5000)
  assert.equal(taskElapsedMs(fresh, 6000), 1000)
  const finished = receiveTaskTiming(timing(12345, { finishedAtMs: 1700000012345 }), old, 7000)
  assert.equal(taskElapsedMs(finished, 999999), 12345)
})
test('missing or invalid historical timestamps never create a panel-based clock', () => {
  assert.equal(receiveTaskTiming(null), null)
  assert.equal(receiveTaskTiming(timing(-1)), null)
  assert.equal(taskElapsedMs(null), null)
})
test('changing the browser wall clock does not affect task elapsed time', () => {
  const original = Date.now
  try {
    Date.now = () => 1
    const clock = receiveTaskTiming(timing(90000), null, 1000)
    Date.now = () => 9999999999999
    assert.equal(taskElapsedMs(clock, 3000), 92000)
  } finally { Date.now = original }
})
