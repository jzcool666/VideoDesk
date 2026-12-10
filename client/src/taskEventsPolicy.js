// 这里检查的是建立事件流时返回的 HTTP 状态。遇到 401 等错误就停止重连，遇到 408 或 429 则允许稍后再试。
/**
 * 4xx 中除请求超时与限流外都不会自行恢复；网络错误和服务端错误继续退避重连。
 */
export function isTerminalStatus(status) {
  return status >= 400 && status < 500 && status !== 408 && status !== 429
}
