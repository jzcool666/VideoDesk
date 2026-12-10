// 模拟切换项目和播放器。旧检索响应应丢弃，当前命中采纳时应继续携带它自己的视频 ID。
import assert from 'node:assert/strict';
import test,{beforeEach} from 'node:test';
import {ref} from 'vue';
import {setAuthToken,clearAuthToken} from './api.js';
import {useProjectEvidenceSearch,projectHitAdoption} from './useProjectEvidenceSearch.js';
beforeEach(()=>{
  const storage=new Map();globalThis.localStorage={getItem:k=>storage.get(k)??null,setItem:(k,v)=>storage.set(k,v),removeItem:k=>storage.delete(k)};
  setAuthToken('test');
});
function fixture(request) {
  const project=ref(1),sources=ref([{id:3},{id:10}]);
  const search=useProjectEvidenceSearch({projectId:()=>project.value,sources:()=>sources.value,request});
  search.reset();search.query.value='Interview findings';
  return {search,project,sources};
}
test('one request includes selected sources and preserves source-specific adoption after playback changes',async()=>{
  let body;
  const candidate={mediaId:3,filename:'NASA',evidence:{startMs:60000,endMs:120000,transcript:'Orion'}};
  const {search}=fixture(async(url,options)=>{body=JSON.parse(options.body);return Response.json({query:'Interview findings',sources:[],hits:[candidate],warnings:[]});});
  await search.search();
  assert.deepEqual(body.mediaIds,[3,10]);
  const adoption=projectHitAdoption(search.result.value.hits[0],'ASR','Orion');
  assert.equal(adoption.mediaId,3);assert.equal(adoption.hit.startMs,60000);
});
test('switching projects aborts and discards a late search without polluting the new scope',async()=>{
  let resolve,signal;
  const {search,project}=fixture((url,options)=>{signal=options.signal;return new Promise(done=>resolve=done);});
  const pending=search.search();project.value=2;search.reset();
  resolve(Response.json({hits:[{mediaId:3}]}));await pending;
  assert.equal(signal.aborted,true);assert.equal(search.result.value,null);assert.equal(search.busy.value,false);
});
test('unlinking sources clears stale candidates while player selection has no effect on results',async()=>{
  const {search,sources}=fixture(async()=>Response.json({hits:[{mediaId:3}],sources:[],warnings:[]}));
  await search.search();sources.value=[{id:10}];search.reset();
  assert.equal(search.result.value,null);assert.deepEqual(search.selected.value,[10]);
});
test('five source limit is explicit and never silently truncates a larger project',async()=>{
  let calls=0;const {search,sources}=fixture(async()=>{calls++;});
  sources.value=Array.from({length:6},(_,i)=>({id:i+1}));search.reset();
  assert.deepEqual(search.selected.value,[]);
  search.selected.value=[1,2,3,4,5,6];await search.search();
  assert.equal(calls,0);assert.match(search.error.value,/1–5/);
});
test('logout and unmount drop late results and release the browser request',async()=>{
  let resolve,signal;const {search}=fixture((url,options)=>{signal=options.signal;return new Promise(done=>resolve=done);});
  const pending=search.search();clearAuthToken();search.dispose();
  resolve(Response.json({hits:[{mediaId:3}]}));await pending;
  assert.equal(signal.aborted,true);assert.equal(search.result.value,null);
});
test('partial failures remain visible with successful candidates and a new error clears old results',async()=>{
  let fail=false;
  const {search}=fixture(async()=> fail?new Response('Busy',{status:503}):Response.json({query:'one',sources:[{mediaId:3,status:'SEARCHED'},{mediaId:10,status:'NOT_READY'}],hits:[{mediaId:3}],warnings:['Keyword fallback']}));
  await search.search();assert.equal(search.result.value.sources[1].status,'NOT_READY');
  fail=true;await search.search();assert.equal(search.result.value,null);assert.equal(search.error.value,'Busy');
});
