// 模拟浏览器侧栏重新打开或登录失效，检查能否恢复任务，同时避免重复导入视频或再次提交分析。
import assert from 'node:assert/strict'
import test from 'node:test'

// Exercise the real event handlers with only Chrome and DOM I/O replaced.
class Element {
  constructor() {
    this.value = ''
    this.hidden = true
    this.disabled = false
    this.className = ''
    this.children = []
    this.dataset = {}
    this.handlers = new Map()
    this.classList = {
      toggle: (name, enabled) => {
        const names = new Set(this.className.split(' ').filter(Boolean))
        if (enabled) names.add(name)
        else names.delete(name)
        this.className = [...names].join(' ')
      },
      add: (...names) => names.forEach(name => this.classList.toggle(name, true)),
      remove: (...names) => names.forEach(name => this.classList.toggle(name, false))
    }
  }
  addEventListener(name, handler) { this.handlers.set(name, handler) }
  replaceChildren(...children) { this.children = children }
  append(...children) { this.children.push(...children) }
}

const flush = () => new Promise(resolve => setImmediate(resolve))

test('401 during import or automatic routing keeps the login view and stops submission', async () => {
  for (const failAt of ['upload', 'route']) {
    const elements = new Map()
    const element = id => {
      if (!elements.has(id)) elements.set(id, new Element())
      return elements.get(id)
    }
    globalThis.document = { getElementById: element, createElement: () => new Element() }
    const tokens = {authToken:'expired-token'}
    globalThis.chrome = {
      storage: { local: {
        get: async () => ({...tokens}),
        set: async values => { Object.assign(tokens,values) },
        remove: async keys => { for (const key of [].concat(keys)) delete tokens[key] }
      } },
      tabs: { query: async () => [] }
    }
    const requests = []
    globalThis.fetch = async (url, options) => {
      requests.push(url)
      if (url.includes('/media/upload-url')) {
        assert.equal(options.body.get('url'), 'https://vimeo.com/1234')
        if (failAt === 'upload') return new Response('expired', { status: 401 })
        return Response.json({ code: 0, message: 'success', data: { id: 7 } })
      }
      if (url.includes('/analysis/route')) return new Response('expired', { status: 401 })
      throw new Error(`unexpected request: ${url}`)
    }
    await import(`../sidepanel.js?auth-case=${failAt}`)
    await flush()
    element('video-url').value = 'vimeo.com/1234'
    element('goal').value = 'summarize the video'
    element('mode').value = 'AUTO'
    await element('submit-btn').handlers.get('click')()
    assert.equal(element('login-view').hidden, false)
    assert.equal(element('ready-view').hidden, true)
    assert.equal(element('running-view').hidden, true)
    assert.equal(element('submit-btn').disabled, false)
    assert.equal(element('result').className, 'result')
    assert.deepEqual(tokens, {})
    assert.equal(requests.some(url => url.includes('/analysis/ai?')), false)
  }
})

test('reopening the side panel resumes a submitted task without importing or charging again',async()=>{
  const elements=new Map();
  const element=id=>{
    if(!elements.has(id))elements.set(id,new Element());
    return elements.get(id);
  };
  globalThis.document={getElementById:element,createElement:()=>new Element()};
  const saved={url:'https://youtu.be/example',goal:'Check',mode:'GENERAL',mediaId:23,submitted:true};
  globalThis.chrome={storage:{local:{get:async()=>({'videodesk:authToken':'fixture','videodesk:analysisTask':saved})}},
    tabs:{query:async()=>[]}};
  const calls=[];
  globalThis.fetch=async(url,options)=>{
    calls.push([url,options.method || 'GET']);
    return new Response('data: {"state":"FAILED","message":"original task"}\n\n',{headers:{'Content-Type':'text/event-stream'}});
  };
  await import('../sidepanel.js?restore-original');
  await flush();
  assert.equal(element('resume-btn').hidden,false);
  await element('resume-btn').handlers.get('click')();
  await flush();
  assert.equal(calls.length,1);
  assert.equal(calls[0][1],'GET');
  assert.match(calls[0][0],/id=23/);
});
