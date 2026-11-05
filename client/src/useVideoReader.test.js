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
