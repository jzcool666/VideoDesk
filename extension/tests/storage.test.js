// 模拟扩展存储中的新旧令牌和迁移失败，检查用户已有会话在读取、迁移与退出后的结果。
import assert from 'node:assert/strict'
import test,{beforeEach} from 'node:test'
import {getToken,setToken,clearToken} from '../lib/storage.js'

let values
beforeEach(()=>{
  values={}
  globalThis.chrome={storage:{local:{get:async()=>({...values}),set:async data=>Object.assign(values,data),
    remove:async keys=>{for(const key of [].concat(keys))delete values[key]}}}}
})

test('extension migrates old sessions and prefers an existing namespaced login',async()=>{
  values.authToken='legacy'
  assert.equal(await getToken(),'legacy')
  assert.deepEqual(values,{'videodesk:authToken':'legacy'})
  values.authToken='stale'
  await setToken('new')
  assert.equal(await getToken(),'new')
  await clearToken()
  assert.equal(await getToken(),null)
})

test('extension retains an old session if storage migration fails',async()=>{
  values.authToken='legacy'
  chrome.storage.local.set=async()=>{throw new Error('quota')}
  assert.equal(await getToken(),'legacy')
  assert.equal(values.authToken,'legacy')
})
