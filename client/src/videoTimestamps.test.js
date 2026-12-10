// 将时间写进正文、代码、链接等位置，验证只有合适的文本变成视频跳转链接。
import assert from 'node:assert/strict'
import test from 'node:test'
import { marked } from 'marked'
import { linkTimestampTokens } from './videoTimestamps.js'

const render = (markdown, options) => marked.parser(linkTimestampTokens(marked.lexer(markdown), options))

test('timestamps in prose, lists and tables link correctly, including long videos', () => {
  const html = render('**证据 [01:02]**\n\n- [123:45]\n\n| 时间 |\n| --- |\n| [2:03:04] |')
  assert.match(html, /href="#video-t=62"/)
  assert.match(html, /href="#video-t=7425"/)
  assert.match(html, /href="#video-t=7384"/)
})

test('code, escaped timestamps and existing link destinations remain literal', () => {
  const source = '`[01:02]`\n\n```js\nconst t = "[01:02]"\n```\n\n\\[01:02] [[01:02]](https://example.com)'
  const html = render(source)
  assert.doesNotMatch(html, /#video-t=/)
  assert.match(html, /<code>\[01:02\]<\/code>/)
  assert.match(html, /href="https:\/\/example.com"/)
})

test('invalid times and unsafe integers stay text without corrupting surrounding prose', () => {
  const html = render('[01:99] [1:60:00] [99999999999999999999:00] valid [00:00] end')
  assert.equal((html.match(/#video-t=/g) || []).length, 1)
  assert.match(html, /\[01:99\]/)
  assert.match(html, /#video-t=0/)
  assert.match(html, /end/)
})

test('raw HTML links and inline code are not given nested timestamp anchors', () => {
  const html = render('<a href="https://example.com">[01:02]</a> <code>[01:02]</code> [00:03]')
  assert.equal((html.match(/#video-t=/g) || []).length, 1)
  assert.match(html, /#video-t=3/)
})

test('AI prose formats millisecond ranges in headings, emphasis, lists and tables while links still seek', () => {
  const html = render('## 60000–120000ms\n\n**120000毫秒**\n\n- [01:00] 0–60000ms\n\n| 时间 |\n| --- |\n| 3600000–3661000 ms |', { readableTimes: true })
  assert.match(html, /<h2>1:00–2:00<\/h2>/)
  assert.match(html, /<strong>2:00<\/strong>/)
  assert.match(html, /href="#video-t=60"/)
  assert.match(html, /0:00–1:00/)
  assert.match(html, /1:00:00–1:01:01/)
  assert.doesNotMatch(html, /\d+\s*(?:ms|毫秒)/)
})

test('readable AI times preserve code, blockquotes, existing links and raw HTML', () => {
  const html = render('`60000ms`\n\n```txt\n60000ms\n```\n\n> 原文：60000ms\n\n[60000ms](https://example.com/60000ms)\n\n<a href="https://example.com/60000ms">60000ms</a> prose 60000ms', { readableTimes: true })
  assert.match(html, /<code>60000ms<\/code>/)
  assert.match(html, /<blockquote>\n<p>原文：60000ms<\/p>/)
  assert.match(html, /href="https:\/\/example.com\/60000ms">60000ms<\/a>/)
  assert.match(html, /prose 1:00/)
})

test('transcript rendering keeps millisecond notation unless AI time formatting is enabled', () => {
  const html = render('原文 60000–120000ms；120000毫秒')
  assert.match(html, /60000–120000ms；120000毫秒/)
})
