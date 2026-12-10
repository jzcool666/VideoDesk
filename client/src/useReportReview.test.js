// 模拟保存冲突和后台刷新，检查本地草稿能否保留，以及确认请求指向哪一版。
import assert from 'node:assert/strict';
import test, {beforeEach} from 'node:test';
import {useReportReview, reportDetailIsCurrent} from './useReportReview.js';
import {setAuthToken, clearAuthToken} from './api.js';
import {reactive} from 'vue';

beforeEach(() => {
  const storage = new Map();
  globalThis.localStorage = {getItem: k => storage.get(k) ?? null, setItem: (k,v) => storage.set(k,v), removeItem: k => storage.delete(k)};
  setAuthToken('test');
});
const draft = () => ({title:'AI original', sections:[{heading:'Findings',claims:[{text:'Original',evidenceIds:[7]}]}],limitations:[]});
const fixture = request => {
  const detail = reactive({task:{id:3,version:2},result:draft(),review:null});
  let changes = 0;
  const review = useReportReview({detail:()=>detail,projectId:()=>1,changed:()=>changes++,request});
  return {review,detail,changes:()=>changes};
};
test('editing is isolated from original and polling never replaces unsaved content', async () => {
  const {review,detail} = fixture(async()=>[]);
  review.begin();
  review.form.value.sections[0].claims[0].text = 'Human correction';
  detail.review = {number:1,content:draft(),status:'DRAFT'};
  assert.equal(review.baseRevision.value,0);
  assert.equal(review.form.value.sections[0].claims[0].text,'Human correction');
  assert.equal(detail.result.sections[0].claims[0].text,'Original');
});
test('conflict preserves local edits and the original base version', async () => {
  const {review} = fixture(async()=>{throw Object.assign(new Error('Conflict: newer revision'),{status:409});});
  review.begin();review.form.value.title='Local title';review.note.value='Review';
  await review.save();
  assert.equal(review.editing.value,true);
  assert.equal(review.form.value.title,'Local title');
  assert.equal(review.baseRevision.value,0);
  assert.match(review.error.value,/Conflict/);
});
test('save sends captured base and confirmation targets the displayed revision', async () => {
  const calls=[];
  const {review,detail,changes} = fixture(async(path,method,body)=>{
    calls.push({path,method,body});
    if(method==='POST') return {number:path.endsWith('/confirm')?2:1,content:draft(),status:'DRAFT'};
    return [];
  });
  review.begin();review.note.value='Corrected';await review.save();
  assert.equal(calls[0].body.baseRevision,0);
  assert.equal(review.editing.value,false);
  detail.review = {number:1,content:draft(),status:'DRAFT'};
  review.checked.value=true;review.note.value='Checked';await review.confirm();
  assert.equal(calls[2].body.baseRevision,1);
  assert.equal(calls[2].body.checked,true);
  assert.equal(changes(),2);
});
test('logout and disposal discard late saves', async () => {
  let resolve;
  const {review,changes} = fixture(()=>new Promise(done=>{resolve=done;}));
  review.begin();const saving=review.save();clearAuthToken();review.dispose();
  resolve({number:1});await saving;
  assert.equal(changes(),0);
  assert.equal(review.editing.value,true);
});
test('late polling cannot roll a human revision backwards at the same task version', () => {
  const current={task:{id:3,version:2},review:{number:4}};
  assert.equal(reportDetailIsCurrent(current,{task:{id:3,version:2},review:{number:3}}),false);
  assert.equal(reportDetailIsCurrent(current,{task:{id:3,version:2},review:{number:5}}),true);
});
test('a saved revision remains the editing base when the follow-up refresh fails', async () => {
  const {review,changes} = fixture(async(path,method)=>{
    if (method === 'POST') return {number:1,content:{...draft(),title:'Saved human title'},status:'DRAFT'};
    throw new Error('History unavailable');
  });
  review.begin();await review.save();
  assert.equal(changes(),1);
  assert.equal(review.latest.value.number,1);
  review.begin();
  assert.equal(review.baseRevision.value,1);
  assert.equal(review.form.value.title,'Saved human title');
});

test('a newer revision revokes the previous check while preserving the review note',async()=>{
  const calls=[];
  const {review,detail}=fixture(async(path,method,body)=>{calls.push(body);return [];});
  detail.review={number:1,content:draft(),status:'DRAFT'};
  review.checked.value=true;
  review.note.value='Checked revision one';
  detail.review={number:2,content:draft(),status:'DRAFT'};
  await review.confirm();
  assert.equal(review.checked.value,false);
  assert.equal(review.note.value,'Checked revision one');
  assert.deepEqual(calls,[]);
});
