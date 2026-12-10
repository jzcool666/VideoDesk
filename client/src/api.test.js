// 模拟接口响应和过期的 401。比较旧请求返回前后的令牌，可见为什么不能让它注销刚刚登录的新账号。
import assert from 'node:assert/strict'
import test, { beforeEach } from 'node:test'
import { apiRequest, setAuthToken, jsonRequest, textRequest, streamRequest } from './api.js'

beforeEach(() => {
  const storage = new Map()
  globalThis.localStorage = {
    getItem: key => storage.get(key) ?? null,
    setItem: (key, value) => storage.set(key, value),
    removeItem: key => storage.delete(key)
  }
  globalThis.window = new EventTarget()
})

test('typed JSON/text helpers retain accepted payloads and HTTP conflict status', async () => {
  globalThis.fetch = async () => new Response(JSON.stringify({code:0,message:'OK',data:{id:7}}),
    {status:202,headers:{'Content-Type':'application/json'}})
  assert.deepEqual(await jsonRequest('/media/7/index/rebuild'), {id:7})
  globalThis.fetch = async () => new Response('exported report', {headers:{'Content-Type':'text/plain'}})
  assert.equal(await textRequest('/report/export'), 'exported report')
  globalThis.fetch = async () => new Response(JSON.stringify({code:409,message:'来源已变化',data:null}),
    {status:409,headers:{'Content-Type':'application/json'}})
  await assert.rejects(jsonRequest('/media/7/index/rebuild'), error => error.status===409 && error.message==='来源已变化')
})

test('typed streaming helper leaves stream ownership with caller and preserves AbortError', async () => {
  const response=new Response('data: ready\n\n',{headers:{'Content-Type':'text/event-stream'}})
  globalThis.fetch=async()=>response
  assert.equal(await streamRequest('/analysis/events'),response)
  assert.equal(response.bodyUsed,false)
  const aborted=new DOMException('cancelled','AbortError')
  globalThis.fetch=async()=>{throw aborted}
  await assert.rejects(streamRequest('/analysis/events'),error=>error===aborted)
})

test('API network failures produce an actionable message', async () => {
  globalThis.localStorage = { getItem: () => null }
  globalThis.fetch = async () => {
    throw new TypeError('fetch failed')
  }

  await assert.rejects(apiRequest('/health'), /请确认后端已启动且地址配置正确/)
})

test('a stale 401 cannot log out a newer login', async () => {
  setAuthToken('old-token')
  let respond
  globalThis.fetch = () => new Promise(resolve => { respond = resolve })
  let expired = 0
  window.addEventListener('auth-expired', () => { expired += 1 })
  const request = apiRequest('/media/list')
  setAuthToken('new-token')
  respond(new Response('expired', { status: 401 }))
  await request
  assert.equal(localStorage.getItem('videodesk:authToken'), 'new-token')
  assert.equal(expired, 0)
})

test('a current 401 clears login and reports expiry once', async () => {
  setAuthToken('current-token')
  globalThis.fetch = async () => new Response('expired', { status: 401 })
  let expired = 0
  window.addEventListener('auth-expired', () => { expired += 1 })
  await apiRequest('/media/list')
  assert.equal(localStorage.getItem('videodesk:authToken'), null)
  assert.equal(expired, 1)
})

test('SSE and binary responses are never consumed by JSON unwrapping', async () => {
  for (const contentType of ['text/event-stream', 'audio/mpeg']) {
    const response = new Response('payload', { headers: { 'Content-Type': contentType } })
    globalThis.fetch = async () => response
    assert.equal(await apiRequest('/analysis/events'), response)
    assert.equal(response.bodyUsed, false)
  }
})
