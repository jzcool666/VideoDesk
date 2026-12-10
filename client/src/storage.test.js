// 从旧键恢复资料，再模拟写入失败和重新登录，检查令牌、草稿和上传记录的迁移结果。
import assert from 'node:assert/strict'
import test, {beforeEach} from 'node:test'
import {readStorage,writeStorage,removeStorage} from './storage.js'
import {setAuthToken,clearAuthToken,hasAuthToken} from './api.js'

beforeEach(()=>{
  const values=new Map()
  globalThis.localStorage={getItem:k=>values.get(k)??null,setItem:(k,v)=>values.set(k,v),removeItem:k=>values.delete(k)}
})

test('token, profile, analysis drafts and scoped uploads migrate without losing values',()=>{
  for(const [suffix,legacy] of [['authToken','authToken'],['user','user'],['goal:7','dovideo:goal:7'],['mode:7','dovideo:mode:7'],['upload:7:sample:8:9','upload:7:sample:8:9']]){
    localStorage.setItem(legacy,'saved-value')
    assert.equal(readStorage(suffix),'saved-value')
    assert.equal(localStorage.getItem('videodesk:'+suffix),'saved-value')
    assert.equal(localStorage.getItem(legacy),null)
  }
})

test('new values win and quota failure preserves readable legacy data',()=>{
  localStorage.setItem('videodesk:goal:7','new')
  localStorage.setItem('dovideo:goal:7','old')
  assert.equal(readStorage('goal:7'),'new')
  localStorage.setItem('dovideo:mode:7','LEARNING')
  localStorage.setItem=()=>{throw new Error('quota')}
  assert.equal(readStorage('mode:7'),'LEARNING')
  assert.equal(localStorage.getItem('dovideo:mode:7'),'LEARNING')
})

test('a new login and logout cannot resurrect an older token or profile',()=>{
  localStorage.setItem('authToken','old')
  setAuthToken('new')
  assert.equal(localStorage.getItem('authToken'),null)
  localStorage.setItem('authToken','stale-other-tab')
  clearAuthToken()
  assert.equal(hasAuthToken(),false)
  writeStorage('user','profile',['user'])
  localStorage.setItem('user','legacy-profile')
  removeStorage('user',['user'])
  assert.equal(readStorage('user',['user']),null)
})
