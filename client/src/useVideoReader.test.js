// 验证阅读加载、重复采纳和版本变化。字幕采纳的断言展示原文、时间和字幕版本必须一起传递。
import test,{beforeEach} from 'node:test';
import assert from 'node:assert/strict';
import {useVideoReader} from './useVideoReader.js';
import {setAuthToken,clearAuthToken} from './api.js';
beforeEach(()=>{
  const values=new Map();globalThis.localStorage={getItem:k=>values.get(k),setItem:(k,v)=>values.set(k,v),removeItem:k=>values.delete(k)};
  setAuthToken('owner');
});
const ok=value=>({ok:true,json:async()=>value});
const deferred=()=>{let resolve;return {promise:new Promise(done=>resolve=done),resolve:v=>resolve(v)};};
const chapter={id:'segment-0',startMs:60000,endMs:120000,transcript:'A continuous original quote.',ocrTexts:['SCREEN ORIGINAL']};
test('subtitle adoption carries the exact current subtitle version and cue range',async()=>{
  let sent;const cue={id:'subtitle-0',startMs:1250,endMs:3750,transcript:'用户字幕'};
  const reader=useVideoReader({mediaId:()=>5,request:async path=>ok(path.includes('/playback')?'video':{chapters:[chapter],subtitles:{version:'2:hash'}}),research:async(path,method,body)=>method==='POST'?(sent=body,{id:8}):[{id:3}]});
  await reader.load();assert.equal(await reader.adopt(cue,'SUBTITLE','用户字幕'),true);
  assert.equal(sent.subtitleVersion,'2:hash');assert.equal(sent.startMs,1250);assert.equal(sent.source,'SUBTITLE');reader.dispose();
});
test('loads saved document without an analysis request and keeps playback failure local',async()=>{
  const paths=[];
  const reader=useVideoReader({mediaId:()=>5,request:async path=>{
    paths.push(path);if(path.includes('/playback'))throw new Error('offline');return ok({chapters:[chapter]});
  },research:async()=>[{id:3}]});
  await reader.load();
  assert.equal(reader.document.value.chapters.length,1);assert.match(reader.playbackError.value,/视频/);
  assert.equal(reader.selectedProject.value,3);assert.deepEqual(paths,['/media/5/reading','/media/playback?id=5']);
  assert.equal(reader.error.value,'');
});
test('late refresh cannot replace the next document, and logout discards in-flight data',async()=>{
  const first=deferred(),second=deferred();let n=0;
  const reader=useVideoReader({mediaId:()=>5,request:async path=>path.includes('/playback')?ok('video'): (++n===1?first.promise:second.promise),research:async()=>[]});
  const old=reader.load(),fresh=reader.load();
  second.resolve(ok({title:'New'}));await fresh;first.resolve(ok({title:'Old'}));await old;
  assert.equal(reader.document.value.title,'New');
  const pending=deferred();
  const other=useVideoReader({mediaId:()=>8,request:()=>pending.promise,research:async()=>[]});
  const loading=other.load();clearAuthToken();pending.resolve(ok({title:'private'}));await loading;
  assert.equal(other.document.value,null);
});
test('adopts literal source with its media range, blocks AI reinterpretation and double saves',async()=>{
  const saving=deferred(),calls=[];
  const reader=useVideoReader({mediaId:()=>5,request:async()=>ok({chapters:[chapter]}),research:async(path,method,body)=>{
    if(!method)return [{id:9}];calls.push({path,body});return saving.promise;
  }});
  await reader.load();
  assert.equal(await reader.adopt(chapter,'ASR','AI invented quote'),false);
  assert.equal(calls.length,0);
  const task=reader.adopt(chapter,'ASR','continuous original');
  assert.equal(await reader.adopt(chapter,'ASR','continuous original'),false);
  saving.resolve({id:41});assert.equal(await task,true);
  assert.deepEqual(calls,[{path:'/9/evidence',body:{mediaId:5,startMs:60000,endMs:120000,source:'ASR',quote:'continuous original'}}]);
  assert.match(reader.notice.value,/待核验/);
});
test('failed evidence saves preserve project selection and disposal rejects late success',async()=>{
  const reader=useVideoReader({mediaId:()=>5,request:async()=>ok({chapters:[chapter]}),research:async(path,method)=>{
    if(!method)return [{id:9}];throw new Error('source changed');
  }});
  await reader.load();assert.equal(await reader.adopt(chapter,'OCR','SCREEN ORIGINAL'),false);
  assert.equal(reader.selectedProject.value,9);assert.match(reader.error.value,/source changed/);
  const pending=deferred();
  const other=useVideoReader({mediaId:()=>5,request:async()=>ok({chapters:[chapter]}),research:async(path,method)=>method?pending.promise:[{id:9}]});
  await other.load();const save=other.adopt(chapter,'ASR','original quote');other.dispose();
  pending.resolve({id:99});assert.equal(await save,false);assert.equal(other.notice.value,'');
});

test('adoption prefers the project of origin and asks when the library has several destinations',async()=>{
  for(const [origin,expected] of [[1,1],[null,''],[3,'']]){
    const reader=useVideoReader({mediaId:()=>5,originProject:()=>origin,request:async()=>ok({chapters:[chapter]}),
      research:async()=>[{id:2},{id:1}]});
    await reader.load();
    assert.equal(reader.selectedProject.value,expected);
    reader.dispose();
  }
});

test('first adoption retries the same project request until its details change',async()=>{
  const keys=[];
  const reader=useVideoReader({mediaId:()=>5,request:async()=>ok({chapters:[chapter]}),
    research:async(path,method,body)=>{
      if (!method) return [];
      keys.push(body.creationKey);
      throw new Error('response lost');
    }});
  await reader.load();
  reader.selectedProject.value='new';
  for (const name of ['First','First','Second']) {
    await reader.adopt(chapter,'ASR','original quote',{name,question:'Why?'});
  }
  assert.equal(keys.length,3);
  assert.equal(keys[0],keys[1]);
  assert.notEqual(keys[1],keys[2]);
});

test('workspace handoff reuses the new destination when linking must be retried',async()=>{
  const writes=[];
  const reader=useVideoReader({mediaId:()=>5,request:async()=>ok({chapters:[]}),research:async(path,method,body)=>{
    if(!method)return [];
    writes.push({path,method,body});
    if(path==='')return {id:13,name:body.name};
    if(writes.length===2)throw new Error('关联失败');
  }});
  await reader.load();
  reader.selectedProject.value='new';
  const details={name:'讲解方法',question:'两种解法如何选？'};
  assert.equal(await reader.linkDestination(details),null);
  assert.equal(reader.selectedProject.value,13);
  assert.equal(await reader.linkDestination(details),13);
  assert.deepEqual(writes.map(w=>w.path),['','/13/media','/13/media']);
  assert.deepEqual(writes[2].body,{mediaId:5});
});
