import test from 'node:test';import assert from 'node:assert/strict';import {readingSource} from './readingSources.js';
test('source IDs resolve to their server-provided sentence times without relabelling another source',()=>{
  const doc={chapters:[{id:'segment-0',startMs:0,endMs:60000,cues:[{startMs:1250,endMs:3750,text:'语音原文'}]}],subtitles:{cues:[{startMs:5200,endMs:6900,text:'字幕原文'}]}};
  assert.equal(readingSource(doc,'segment-0'),doc.chapters[0]);assert.equal(readingSource(doc,'utterance-0-0').startMs,1250);assert.equal(readingSource(doc,'subtitle-0').transcript,'字幕原文');
  for(const id of ['utterance-9-0','subtitle-99','subtitle--1','garbage'])assert.equal(readingSource(doc,id),null);
});
