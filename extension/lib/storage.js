// 从扩展存储取登录令牌，支持读取旧键。用户退出时需要同时清理可能恢复旧会话的记录。
const TOKEN_KEY = 'videodesk:authToken'
const LEGACY_TOKEN_KEY = 'authToken'

export async function getToken() {
  const data = await chrome.storage.local.get([TOKEN_KEY, LEGACY_TOKEN_KEY])
  if (data[TOKEN_KEY] !== undefined) return data[TOKEN_KEY] || null
  const legacy = data[LEGACY_TOKEN_KEY]
  if (!legacy) return null
  try { await setToken(legacy) } catch { /* Retain legacy token until the copy succeeds. */ }
  return legacy
}

export async function setToken(token) {
  await chrome.storage.local.set({ [TOKEN_KEY]: token })
  try { await chrome.storage.local.remove(LEGACY_TOKEN_KEY) } catch { /* New login is already saved. */ }
}

export async function clearToken() {
  await chrome.storage.local.remove([TOKEN_KEY, LEGACY_TOKEN_KEY, 'videodesk:analysisTask'])
}
