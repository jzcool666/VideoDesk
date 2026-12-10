// 检查获取目录、显式生成、轮询终止和失败重试，特别关注切换资料版本时的旧响应。
import test,{beforeEach} from 'node:test';
import assert from 'node:assert/strict';
import {useReadingOutline} from './useReadingOutline.js';
import {setAuthToken,clearAuthToken} from './api.js';
beforeEach(()=>{const store=new Map();globalThis.localStorage={getItem:k=>store.get(k),setItem:(k,v)=>store.set(k,v),removeItem:k=>store.delete(k)};setAuthToken('owner');});
const ok=value=>({ok:true,json:async()=>value});
const document=()=>({sourceVersion:'version-a',chapters:[{id:'segment-0'}]});
test('GET does not generate, explicit POST is versioned and polling stops at completion',async()=>{
  const calls=[],scheduled=[];
  const outline=useReadingOutline({mediaId:()=>10,document,request:async(path,options)=>{
    calls.push({path,options});
    return ok(calls.length===1?{status:'NOT_STARTED',attempt:0,topics:[]}:calls.length===2?{status:'QUEUED',attempt:1,topics:[]}:{status:'COMPLETED',topics:[{title:'Topic'}]});
  },schedule:fn=>{scheduled.push(fn);return 1;},cancel:()=>{}});
  await outline.load();assert.equal(calls[0].options.method,'GET');assert.equal(scheduled.length,0);
  await outline.generate();assert.equal(calls[1].options.method,'POST');
  assert.deepEqual(JSON.parse(calls[1].options.body),{sourceVersion:'version-a',retry:false,attempt:0});
  assert.equal(scheduled.length,1);await scheduled[0]();
  assert.equal(outline.view.value.status,'COMPLETED');assert.equal(scheduled.length,1);outline.dispose();
});
test('switching source version or logging out discards late directory data',async()=>{
  let done,version='a';
  const outline=useReadingOutline({mediaId:()=>10,document:()=>({sourceVersion:version,chapters:[{}]}),request:()=>new Promise(resolve=>done=resolve)});
  const loading=outline.load();version='b';done(ok({status:'COMPLETED',topics:[{title:'Old'}]}));await loading;assert.equal(outline.view.value,null);
  const again=outline.load();clearAuthToken();done(ok({status:'COMPLETED',topics:[{title:'Private'}]}));await again;assert.equal(outline.view.value,null);outline.dispose();
});
test('failed jobs retry only on a user action and include the previous attempt',async()=>{
  const calls=[];
  const outline=useReadingOutline({mediaId:()=>10,document,request:async(path,options)=>{calls.push(options);return ok({status:'FAILED',attempt:2,error:'busy',topics:[]});},cancel:()=>{}});
  await outline.load();assert.equal(calls.length,1);assert.equal(outline.view.value.status,'FAILED');
  await outline.generate();assert.equal(JSON.parse(calls[1].body).retry,true);assert.equal(JSON.parse(calls[1].body).attempt,2);outline.dispose();
});
