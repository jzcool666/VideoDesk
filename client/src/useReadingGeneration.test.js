// 打开阅读页只恢复已有推荐。显式点击生成才发带来源版本的提交请求。
import test from 'node:test';import assert from 'node:assert/strict';
import {useReadingGeneration} from './useReadingGeneration.js';import {setAuthToken} from './api.js';
test('recommendations load saved state without model submission, with version-bound explicit generation',async()=>{
  const storage=new Map();globalThis.localStorage={getItem:k=>storage.get(k),setItem:(k,v)=>storage.set(k,v),removeItem:k=>storage.delete(k)};setAuthToken('test');
  const calls=[];const generation=useReadingGeneration({mediaId:()=>5,document:()=>({sourceVersion:'v2',chapters:[],subtitles:{cues:[{}]}}),kind:'suggestions',request:async(path,options)=>{calls.push({path,options});return {ok:true,json:async()=>({sourceVersion:'v2',status:'NOT_STARTED',items:[]})};}});
  await generation.load();assert.match(calls[0].path,/reading\/suggestions\?version=v2$/);assert.equal(calls[0].options.method,'GET');
  await generation.generate();assert.equal(calls[1].options.method,'POST');assert.equal(JSON.parse(calls[1].options.body).sourceVersion,'v2');generation.dispose();
});
