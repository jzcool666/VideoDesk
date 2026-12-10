// 统一读写浏览器本地数据。读取项目当前键名时兼顾旧键；登录和注销的清理要防止旧会话被再次读出。
/** Project-owned browser keys, with copy-before-remove migration from known legacy keys. */
export const STORAGE_PREFIX = 'videodesk:'

function aliasesFor(suffix) {
  if (suffix === 'authToken' || suffix === 'user' || suffix.startsWith('upload:')) return [suffix]
  // Compatibility only: these prefixes are never used for new writes.
  if (/^(goal|mode):/.test(suffix)) return [`dovideo:${suffix}`]
  return []
}

export function readStorage(suffix, legacyKeys = aliasesFor(suffix)) {
  try {
    const current = localStorage.getItem(STORAGE_PREFIX + suffix)
    if (current !== null && current !== undefined) return current
    for (const legacy of legacyKeys) {
      const value = localStorage.getItem(legacy)
      if (value === null || value === undefined) continue
      try { writeStorage(suffix, value, legacyKeys) } catch { /* Keep the original on quota failure. */ }
      return value
    }
  } catch { /* Storage may be blocked; callers can still use in-memory state. */ }
  return null
}

export function writeStorage(suffix, value, legacyKeys = aliasesFor(suffix)) {
  localStorage.setItem(STORAGE_PREFIX + suffix, value)
  for (const legacy of legacyKeys) {
    try { localStorage.removeItem(legacy) } catch { /* The new value has already been committed. */ }
  }
}

export function removeStorage(suffix, legacyKeys = aliasesFor(suffix)) {
  let failure
  for (const key of [STORAGE_PREFIX + suffix, ...legacyKeys]) {
    try { localStorage.removeItem(key) } catch (error) { failure ||= error }
  }
  if (failure) throw failure
}
