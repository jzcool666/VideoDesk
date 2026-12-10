// 比较有毫秒单位、已有时钟格式和普通数字的文本，验证时间格式化仅作用于应转换的部分。
import test from 'node:test';
import assert from 'node:assert/strict';
import {readingTime,readableAnalysisTime} from './readingTime.js';
test('reader time is readable through one hour without changing numeric input',()=>{
  assert.equal(readingTime(120000),'2:00');assert.equal(readingTime(3601000),'1:00:01');
  assert.equal(readingTime(-1),'');assert.equal(readingTime('invalid'),'');
});
test('formats explicit millisecond ranges, grouped ranges and individual timestamps',()=>{
  assert.equal(readableAnalysisTime('视频事实｜60000–120000 ms 结构摘要'),'视频事实｜1:00–2:00 结构摘要');
  assert.equal(readableAnalysisTime('0–60000、60000–120000、120000–180000 ms 三段'),'0:00–1:00、1:00–2:00、2:00–3:00 三段');
  assert.equal(readableAnalysisTime('60000ms–120000ms；120000毫秒'),'1:00–2:00；2:00');
});
test('unlabelled quantities, decimals, identifiers and existing clock times remain literal',()=>{
  const text='样本40份，62.5%，120000条，1:00–2:00，id60000ms，1.60000ms';
  assert.equal(readableAnalysisTime(text),text);
  const original='60000–120000 ms';readableAnalysisTime(original);assert.equal(original,'60000–120000 ms');
});
test('grouped thousands in real AI sentence times render as clocks without partially rewriting malformed numbers',()=>{
  assert.equal(readableAnalysisTime('（25,740–28,000 ms），30,380ms'),'（0:25–0:28），0:30');
  assert.equal(readableAnalysisTime('12,34ms；1.25ms；25,740份'),'12,34ms；1.25ms；25,740份');
});
