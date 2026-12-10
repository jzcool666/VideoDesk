// 模拟重复发送问题和账号切换，验证请求标识的复用范围及晚到的回答归属。
import test from 'node:test';
import assert from 'node:assert/strict';
import {useReadingQuestions} from './useReadingQuestions.js';
import {clearAuthToken,setAuthToken} from './api.js';

const selection={chapterId:'segment-0',source:'ASR',quote:'literal',startMs:0,endMs:60000};
function setup(request) {
  const storage=new Map();globalThis.localStorage={getItem:k=>storage.get(k)||null,setItem:(k,v)=>storage.set(k,v),removeItem:k=>storage.delete(k)};setAuthToken('test');
  let id=10,doc={sourceVersion:'v1',chapters:[{id:'segment-0'}]},counter=0;
  const scheduled=[],cancelled=[];
  const questions=useReadingQuestions({mediaId:()=>id,document:()=>doc,request,
    uuid:()=>`request-${++counter}`,schedule:fn=>(scheduled.push(fn),scheduled.length),cancel:timer=>cancelled.push(timer)});
  return {...questions,scheduled,cancelled,setId:v=>{id=v;},setDocument:v=>{doc=v;}};
}
const response=(value,status=200)=>({ok:status<400,status,json:async()=>value,text:async()=>String(value)});
const row=(body,status='QUEUED')=>({id:1,requestId:body.requestId,sourceVersion:body.sourceVersion,status,attempt:1,selection:body});
const deferred=()=>{let resolve;return {promise:new Promise(done=>{resolve=done;}),resolve};};

test('GET restores durable questions and polls pending work without resubmitting',async()=>{
  let calls=0;
  const q=setup(async()=>response([row({sourceVersion:'v1'},++calls===1?'RUNNING':'COMPLETED')]));
  await q.load();assert.equal(q.rows.value[0].status,'RUNNING');assert.equal(q.scheduled.length,1);
  await q.scheduled[0]();assert.equal(q.rows.value[0].status,'COMPLETED');assert.equal(q.scheduled.length,1);q.dispose();
});
test('failed HTTP submissions keep the same idempotency key and changing input creates another',async()=>{
  const bodies=[];const q=setup(async(path,options)=>{
    if(options?.method==='POST'){bodies.push(JSON.parse(options.body));throw new Error('connection lost');}return response([]);
  });await q.load();
  assert.equal(await q.ask(selection,'Why?'),false);await q.ask(selection,'Why?');await q.ask(selection,'Different?');
  assert.equal(bodies[0].requestId,bodies[1].requestId);assert.notEqual(bodies[1].requestId,bodies[2].requestId);
  assert.equal(bodies[0].quote,'literal');assert.equal(bodies[0].chapterId,'segment-0');assert.equal('startMs' in bodies[0],false);
});
test('late answers cannot cross media, source versions or login sessions',async()=>{
  for(const change of [q=>q.setId(11),q=>q.setDocument({sourceVersion:'v2',chapters:[{}]}),()=>clearAuthToken()]){
    const pending=deferred();const q=setup(async()=>pending.promise);const loading=q.load();change(q);
    pending.resolve(response([row({sourceVersion:'v1'},'COMPLETED')]));await loading;assert.deepEqual(q.rows.value,[]);q.dispose();
  }
});
test('only explicit failed task retry uses its saved source and current attempt',async()=>{
  let sent;const q=setup(async(path,options)=>options?.method==='POST'?(sent=JSON.parse(options.body),response(row(sent))):response([]));
  await q.load();await q.retry({...row({...selection,sourceVersion:'v1',question:'Why?',requestId:'saved'},'FAILED'),attempt:2});
  assert.equal(sent.requestId,'saved');assert.equal(sent.attempt,2);assert.equal(sent.retry,true);assert.equal(sent.quote,'literal');
  assert.equal(await q.ask(selection,'Other?'),false);q.dispose();
});
test('stale source blocks generation and does not loop on errors',async()=>{
  let posts=0;const q=setup(async(path,options)=>options?.method==='POST'?(posts++,response(null)):response('source changed',409));
  await q.load();assert.equal(q.stale.value,true);assert.equal(await q.ask(selection,'Why?'),false);assert.equal(posts,0);assert.equal(q.scheduled.length,0);
});
test('disposing aborts pending reads and cancels future polling',async()=>{
  let signal;const pending=deferred();const q=setup(async(path,options)=>{signal=options.signal;return pending.promise;});
  const loading=q.load();q.dispose();assert.equal(signal.aborted,true);
  pending.resolve(response([row({sourceVersion:'v1'},'RUNNING')]));await loading;assert.deepEqual(q.rows.value,[]);assert.equal(q.scheduled.length,0);
});
test('frame submissions send an index, not client image URLs, timestamps or claimed quotes',async()=>{
  let sent;const q=setup(async(path,options)=>options?.method==='POST'?(sent=JSON.parse(options.body),response(row(sent))):response([]));
  await q.load();await q.ask({chapterId:'segment-0',source:'FRAME',quote:'',frameIndex:2,timestampMs:12345,previewUrl:'http://private/image.png'},'What is visible?');
  assert.equal(sent.frameIndex,2);assert.equal(sent.quote,'');assert.equal('timestampMs' in sent,false);assert.equal('previewUrl' in sent,false);q.dispose();
});
