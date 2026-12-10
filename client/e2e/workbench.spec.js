// 从浏览器操作验证整条用户流程。跟一个 test 看它先准备哪些接口响应，再点哪个控件，最后断言页面出现什么。
import {test,expect} from '@playwright/test';
import fs from 'node:fs/promises';

// Self-authored fixture data. No private interviews, provider requests or real credentials.
const quote='每条研究结论都应保留来源，并由人核验。';
const media={id:1,filename:'videodesk-original.mp4',displayTitle:'VideoDesk 自制研究示例',status:'COMPLETED',uploadTime:'2026-11-05T12:00:00'};
const project={id:1,name:'视频研究如何保留证据',question:'怎样让视频研究结论可回看、可追溯？'};
const card={id:1,mediaId:1,startMs:0,endMs:60000,source:'ASR',quote,note:'先核对原文，再将结论用于报告。',tag:'来源与核验',confirmed:true,version:1,createdAt:'2026-11-05T12:00:00'};
const content={title:'视频研究的来源与人工核验',sections:[{heading:'让结论回到原始资料',claims:[{text:'研究结论应保留来源，并经过人工核验。',evidenceIds:[1]}]}],limitations:['本页使用自制演示数据和隔离接口，未调用真实模型。']};
const report={id:1,status:'COMPLETED',version:1,createdAt:'2026-11-05T12:00:00',attempt:1};

async function fixture(page){
  await page.addInitScript(()=>{
    localStorage.setItem('authToken','fixture-not-a-real-token');
    localStorage.setItem('user',JSON.stringify({id:1,nickname:'VideoDesk 演示'}));
  });
  await page.route('**/*',async route=>{
    const u=new URL(route.request().url()),p=u.pathname;
    if(p==='/fixture/original.mp4'){
      const video=await fs.readFile(new URL('./fixtures/original.mp4',import.meta.url));
      const range=route.request().headers().range?.match(/^bytes=(\d+)-(\d*)$/);
      if(range){
        const start=Number(range[1]),end=Math.min(range[2]?Number(range[2]):video.length-1,video.length-1);
        return route.fulfill({status:206,contentType:'video/mp4',headers:{'Accept-Ranges':'bytes','Content-Range':`bytes ${start}-${end}/${video.length}`},body:video.subarray(start,end+1)});
      }
      return route.fulfill({contentType:'video/mp4',headers:{'Accept-Ranges':'bytes'},body:video});
    }
    if(p==='/fixture/frame.png')return route.fulfill({contentType:'image/png',body:await fs.readFile(new URL('./fixtures/frame.png',import.meta.url))});
    if(!/^\/(media|research|analysis|user|health)(\/|$)/.test(p))return route.continue();
    let data;
    if(p==='/media/list')data=[media];
    else if(p==='/media/1/processing')data={kind:null,state:'NOT_STARTED'};
    else if(p==='/media/1/index')data={status:'READY',sourceVersion:'a'.repeat(64),keywordAvailable:true,localVectorsAvailable:true,remotePresent:true,error:null};
    else if(p==='/media/1/reading')data={media,sourceVersion:'fixture-source-v1',analysisGoal:'',analysis:null,legacyAnalysis:'',automaticReviewPassed:false,
      chapters:[{id:'segment-0',title:'资料与证据',startMs:0,endMs:60000,transcript:quote,ocrTexts:['VIDEO RESEARCH / SOURCE / REVIEW'],frames:[{index:0,label:'自制示例画面',timestampMs:1250}],commentary:[],cues:[{startMs:1250,endMs:3750,text:quote}]}],subtitles:{revision:0,filename:'',hash:'',version:'0:',cues:[]}};
    else if(p==='/media/1/reading/frames/segment-0/0')data='/fixture/frame.png';
    else if(p==='/media/1/reading/questions')data=[];
    else if(p==='/media/1/reading/outline')data={status:'COMPLETED',attempt:1,topics:[{id:'topic-0',title:'来源与核验',segmentIds:['segment-0'],chapterIds:['segment-0'],startMs:0,endMs:60000,children:[]}]};
    else if(p==='/media/1/reading/suggestions')data={status:'COMPLETED',attempt:1,items:[{question:'为什么结论需要保留原文来源？',chapterId:'segment-0',source:'ASR',quote}]};
    else if(p==='/media/playback')data='/fixture/original.mp4';
    else if(p==='/research/projects')data=[project];
    else if(p==='/research/projects/1/media')data=[media];
    else if(p==='/research/projects/1/evidence')data=[card];
    else if(p==='/research/projects/1/reports')data=[report];
    else if(p==='/research/projects/1/reports/1')data={task:report,snapshot:{schemaVersion:1,projectName:project.name,question:project.question,evidence:[{card,filename:media.filename}]},result:content,review:null};
    else if(p.endsWith('/revisions'))data=[];
    else if(p.includes('events'))return route.fulfill({status:200,contentType:'text/event-stream',body:': fixture\n\n'});
    else if(p.includes('status'))data={state:'NOT_STARTED',message:'尚未提交'};
    else if(p==='/health')data='UP';
    else if(p==='/user/logout')data=null;
    else return route.fulfill({status:404,contentType:'application/json',body:JSON.stringify({code:404,message:'Fixture route missing',data:null})});
    return route.fulfill({contentType:'application/json',body:JSON.stringify({code:0,message:'OK',data})});
  });
}

async function screenshot(page,name){
  if(!process.env.UPDATE_DOC_SCREENSHOTS)return;
  await fs.mkdir('../docs/images',{recursive:true});
  await page.evaluate(()=>document.fonts.ready);
  await page.screenshot({path:`../docs/images/${name}.png`,fullPage:true,animations:'disabled'});
}

test('reading shows source text, timed utterances and safe navigation',async({page})=>{
  await fixture(page);
  const errors=[];page.on('pageerror',error=>errors.push(error.message));
  await page.goto('/#/videos/1/read');
  await expect(page).toHaveTitle('VideoDesk · 视频智能分析与研究工作台');
  expect(await page.evaluate(()=>({token:localStorage.getItem('videodesk:authToken'),legacy:localStorage.getItem('authToken'),user:!!localStorage.getItem('videodesk:user')})))
    .toEqual({token:'fixture-not-a-real-token',legacy:null,user:true});
  await expect(page.locator('.reader-original').first()).toHaveText(quote);
  await page.locator('summary').filter({hasText:/逐句回看/}).click();
  await expect(page.locator('.reader-cues')).toContainText(quote);
  await expect(page.getByRole('button',{name:'生成推荐问题',exact:true})).toHaveCount(0);
  await expect.poll(()=>page.locator('video').evaluate(video=>video.readyState)).toBeGreaterThanOrEqual(2);
  await page.locator('video').evaluate(async video=>{await video.play();video.pause();});
  await screenshot(page,'videodesk-reading');
  await page.getByRole('link',{name:'视频资料库',exact:true}).click();
  await expect(page).toHaveURL(/#\/library$/);
  expect(errors).toEqual([]);
});

test('evidence workspace and report revision keep human edits',async({page})=>{
  await fixture(page);
  await page.goto('/#/workspaces/1/evidence');
  await expect(page.getByRole('heading',{name:project.name,exact:true})).toBeVisible();
  await expect(page.locator('.research-workspace')).toContainText(quote);
  await screenshot(page,'videodesk-evidence');
  await page.getByRole('link',{name:'报告交付',exact:true}).click();
  await page.locator('summary').filter({hasText:'查看原始 AI 草稿'}).click();
  await expect(page.getByRole('heading',{name:content.title,exact:true})).toBeVisible();
  await screenshot(page,'videodesk-report');
  await page.getByRole('button',{name:'编辑并保存人工版本',exact:true}).click();
  await page.getByRole('textbox',{name:'报告标题',exact:true}).fill('本地待保存的修订');
  await expect(page.getByRole('textbox',{name:'报告标题',exact:true})).toHaveValue('本地待保存的修订');
  page.once('dialog',dialog=>dialog.dismiss());
  await page.getByRole('link',{name:'视频资料库',exact:true}).click();
  await expect(page).toHaveURL(/reports$/);
  await expect(page.getByRole('textbox',{name:'报告标题',exact:true})).toHaveValue('本地待保存的修订');
});

test('authentication dialog supports keyboard and restores focus',async({page})=>{
  await page.route('**/health', route => route.fulfill({json: {code: 0, message: 'OK', data: 'UP'}}));
  await page.goto('/');
  const open=page.getByRole('button',{name:'登录 / 注册',exact:true});
  await open.click();
  const dialog=page.getByRole('dialog',{name:/登录|注册/});
  await expect(dialog).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(dialog).toBeHidden();
  await expect(open).toBeFocused();
});

test('index rebuild and reparse remain explicit and source-bound after integration',async({page})=>{
  await fixture(page);
  const requests=[];
  await page.route('**/media/1/index/rebuild',route=>{
    requests.push({path:'index',method:route.request().method(),body:route.request().postDataJSON()});
    return route.fulfill({status:202,contentType:'application/json',body:JSON.stringify({code:0,message:'OK',data:{status:'QUEUED'}})});
  });
  await page.route('**/media/1/reparse',route=>{
    requests.push({path:'reparse',method:route.request().method()});
    return route.fulfill({status:202,contentType:'application/json',body:JSON.stringify({code:0,message:'OK',data:null})});
  });
  await page.goto('/#/videos/1/read');
  await page.getByRole('tab',{name:'观点与研究记录'}).click();
  await page.getByText('资料处理与检索索引',{exact:true}).click();
  await expect(page.locator('.media-processing')).toContainText('索引就绪');
  expect(requests).toEqual([]);
  await page.getByRole('button',{name:'重建检索索引（可能产生模型费用）',exact:true}).click();
  await expect(page.locator('.media-processing')).toContainText('任务已持久保存');
  expect(requests[0]).toMatchObject({path:'index',method:'POST',body:{expectedSourceVersion:'a'.repeat(64)}});
  expect(requests[0].body.requestId).toMatch(/^[a-f0-9-]{36}$/);
  await page.getByRole('button',{name:'重新解析语音与画面（可能产生费用）',exact:true}).click();
  await expect.poll(()=>requests.length).toBe(2);
  expect(requests[1]).toEqual({path:'reparse',method:'POST'});
});

test('failed transcription retries only the requested audio task',async({page})=>{
  await fixture(page);
  const commands=[];
  await page.route('**/media/1/processing',r=>r.fulfill({json:{code:0,message:'OK',data:{
    kind:'TRANSCRIBE',state:commands.length?'QUEUED':'FAILED',message:'转写服务暂不可用'
  }}}));
  await page.route('**/analysis/transcribe?id=1',r=>{
    commands.push(r.request().method());
    return r.fulfill({status:202,json:{code:0,message:'OK',data:null}});
  });
  await page.goto('/#/videos/1/read');
  await page.getByRole('tab',{name:'观点与研究记录'}).click();
  await page.getByText('资料处理与检索索引',{exact:true}).click();
  await page.getByRole('button',{name:'重试文字转写（可能产生费用）'}).click();
  await expect(page.locator('.media-processing')).toContainText('排队中');
  expect(commands).toEqual(['POST']);
});

test('extracted upload validates input and authentication accepts a new session',async({page})=>{
  await fixture(page);
  await page.goto('/');
  await page.getByRole('textbox',{name:'视频链接',exact:true}).fill('not-a-video-url');
  await page.getByRole('button',{name:'解析视频链接',exact:true}).click();
  await expect(page.getByRole('alert')).toContainText('http/https');
  await page.getByRole('button',{name:'退出登录',exact:true}).click();
  await expect(page.getByRole('button',{name:'登录 / 注册',exact:true})).toBeVisible();
  await page.route('**/user/login',route=>route.fulfill({contentType:'application/json',body:JSON.stringify({code:0,message:'OK',data:{token:'new-fixture-token',userInfo:{id:2,nickname:'新的演示会话'}}})}));
  await page.getByRole('button',{name:'登录 / 注册',exact:true}).click();
  await page.getByLabel('用户名',{exact:true}).fill('fixture');
  await page.getByLabel('密码',{exact:true}).fill('fixture-only');
  await page.getByRole('button',{name:'立即登录',exact:true}).click();
  await expect(page.getByRole('button',{name:'退出登录'})).toHaveAttribute('title',/新的演示会话/);
});

test('home has one collection navigation and highlights file drags on a narrow screen', async ({page}) => {
  await page.setViewportSize({width: 375, height: 812});
  await fixture(page);
  await page.goto('/');
  await expect(page.getByRole('navigation', {name: '主导航'})).toHaveCount(0);
  const collection = page.getByRole('navigation', {name: '资料分类'});
  await expect(collection.getByRole('link', {name: /视频资料库/})).toHaveAttribute('aria-current', 'page');

  const picker = page.getByRole('button', {name: /点击.*拖拽本地文件/});
  await expect(picker).toHaveAccessibleDescription(/MP4.*最大 2 GB/);
  await picker.focus();
  const fileChooser = page.waitForEvent('filechooser');
  await picker.press('Enter');
  await (await fileChooser).setFiles([]);

  const card = page.locator('.upload-magnet');
  const dataTransfer = await page.evaluateHandle(() => {
    const transfer = new DataTransfer();
    transfer.items.add(new File(['fixture'], 'sample.mp4', {type: 'video/mp4'}));
    return transfer;
  });
  await card.dispatchEvent('dragenter', {dataTransfer});
  await expect(card).toHaveClass(/is-dragover/);
  await expect(page.getByRole('button', {name: '松手上传'})).toBeVisible();
  await card.dispatchEvent('dragleave', {dataTransfer});
  await expect(card).not.toHaveClass(/is-dragover/);

  const link = page.getByRole('textbox', {name: '视频链接'});
  await link.fill('not-a-video-url');
  await link.press('Enter');
  await expect(page.getByRole('alert')).toContainText('http/https');

  await collection.getByRole('link', {name: '研究工作区'}).click();
  await expect(page).toHaveURL(/#\/workspaces$/);
  await expect(collection.getByRole('link', {name: '研究工作区'})).toHaveAttribute('aria-current', 'page');
  await expect(page.getByRole('heading', {name: /研究工作区/})).toBeVisible();
  await expect(link).toBeHidden();
});

test('home distinguishes backend availability from browser connectivity', async ({page, context}) => {
  let backendUp = false;
  await page.route('**/health', route => backendUp
    ? route.fulfill({json: {code: 0, message: 'OK', data: 'UP'}})
    : route.fulfill({status: 503}));
  await page.goto('/');
  const status = page.locator('.status-pill');
  await expect(status).toHaveText('服务不可达');
  await expect(status).toHaveClass(/is-unavailable/);

  await context.setOffline(true);
  await expect(status).toHaveText('网络已断开');
  backendUp = true;
  await context.setOffline(false);
  await expect(status).toHaveText('系统就绪');
  await expect(status).toHaveClass(/is-ready/);
});

test('project reading returns to its origin and sends the quote to that project',async({page})=>{
  await fixture(page);
  const saved=[];
  await page.route('**/research/projects?mediaId=1',r=>r.fulfill({json:{code:0,message:'OK',data:[{id:2,name:'另一项目'},project]}}));
  await page.route('**/research/projects/1/evidence',r=>{
    if(r.request().method()!=='POST')return r.fallback();
    saved.push(r.request().postDataJSON());return r.fulfill({json:{code:0,message:'OK',data:{...card,projectId:1}}});
  });
  await page.goto('/#/workspaces/1/sources');
  await page.getByRole('button',{name:'图文阅读',exact:true}).click();
  await page.getByRole('button',{name:'采纳为证据',exact:true}).first().click();
  await expect(page.locator('.reader-adopt select')).toHaveValue('1');
  await page.getByRole('button',{name:'保存待核验证据'}).click();
  await expect.poll(()=>saved.length).toBe(1);
  await page.getByRole('link',{name:'返回项目资料'}).click();
  await expect(page).toHaveURL(/workspaces\/1\/sources$/);
});

// 模拟另一页面抢先保存，重点断言原输入框的草稿以及用户选择的证据是否都能保留。
test('evidence conflict keeps the draft and compare selections reach the report',async({page})=>{
  await fixture(page);
  let posted=null;
  await page.route('**/evidence/1/edit',r=>{
    posted=r.request().postDataJSON();
    return posted.version===1?r.fulfill({status:409,json:{code:409,message:'Conflict'}}):
      r.fulfill({json:{code:0,message:'OK',data:{...card,...posted,version:3}}});
  });
  await page.route('**/evidence/1',r=>r.fulfill({json:{code:0,message:'OK',data:{...card,version:2,note:'另一页的批注'}}}));
  await page.goto('/#/workspaces/1/evidence');
  await page.getByRole('button',{name:'编辑批注'}).click();
  await page.getByLabel('研究批注').fill('本地草稿');
  await page.getByRole('button',{name:'保存证据 #1'}).click();
  await expect(page.getByText(/最新批注：另一页/)).toBeVisible();
  await page.getByRole('button',{name:'保留我的草稿并继续编辑'}).click();
  await page.getByRole('button',{name:'保存证据 #1'}).click();
  await expect.poll(()=>posted?.version).toBe(2);
  expect(posted.note).toBe('本地草稿');
  await page.getByText('跨视频证据对照',{exact:true}).click();
  await page.getByLabel('选择证据 1',{exact:true}).check();
  await page.getByRole('button',{name:/用所选证据准备报告/}).click();
  await expect(page.locator('.reports .choice input')).toBeChecked();
});

test('another tab logging out removes open research materials',async({context,page})=>{
  await fixture(page);
  await page.goto('/#/workspaces/1/evidence');
  await expect(page.locator('.evidence-card')).toBeVisible();
  const other=await context.newPage();
  await fixture(other);
  await other.route('**/user/logout',r=>r.fulfill({json:{code:0,message:'OK',data:null}}));
  await other.goto('/');
  await other.getByRole('button',{name:'退出登录'}).click();
  await expect(page.locator('.evidence-card')).toHaveCount(0);
  await expect(page.getByRole('button',{name:'登录以打开工作区'})).toBeVisible();
});

test('first adoption creates a linked project in place and preserves the excerpt',async({page})=>{
  await fixture(page);
  let body;
  await page.route('**/research/projects?mediaId=1',r=>r.fulfill({json:{code:0,message:'OK',data:[]}}));
  await page.route('**/research/projects/reading-adoptions',r=>{
    body=r.request().postDataJSON();return r.fulfill({json:{code:0,message:'OK',data:{...card,projectId:9}}});
  });
  await page.goto('/#/videos/1/read');
  await page.getByRole('button',{name:'采纳为证据',exact:true}).first().click();
  await page.locator('.reader-adopt select').selectOption('new');
  await page.getByLabel('工作区名称',{exact:true}).fill('新项目');
  await page.getByLabel('研究问题',{exact:true}).fill('来源是什么？');
  await page.getByLabel('摘录连续原文').fill('来源');
  await page.getByRole('button',{name:'保存待核验证据'}).click();
  await expect(page.getByRole('link',{name:'进入工作区'})).toHaveAttribute('href','#/workspaces/9/evidence');
  expect(body.evidence.quote).toBe('来源');
  expect(body.newProject.name).toBe('新项目');
  expect(body.creationKey).toBeTruthy();
});

// 先保存书签和播放位置，再重新加载阅读器。通过重新打开后的界面断言，验证这些数据能跨越组件生命周期。
test('bookmarks and last reading time survive reloading the reader',async({page})=>{
  await fixture(page);
  await page.goto('/#/videos/1/read');
  const video=page.locator('.reader-player video');
  await expect.poll(()=>video.evaluate(v=>v.readyState)).toBeGreaterThanOrEqual(2);
  await video.evaluate(v=>{v.currentTime=1.5});
  await expect.poll(()=>video.evaluate(v=>v.currentTime)).toBeGreaterThan(1);
  await page.getByRole('tab',{name:'书签 (0)'}).click();
  await page.getByLabel('书签备注').fill('核对引文');
  await page.getByRole('button',{name:'收藏当前时间点'}).click();
  await page.reload();
  await page.getByRole('tab',{name:'书签 (1)'}).click();
  await expect(page.getByRole('button',{name:/继续阅读/})).toBeVisible();
  await page.getByRole('button',{name:/00:01 · 核对引文/}).click();
  await expect.poll(()=>video.evaluate(v=>v.currentTime)).toBeGreaterThan(1);
  await page.getByRole('button',{name:/删除 .*书签/}).click();
  await expect(page.getByRole('tab',{name:'书签 (0)'})).toBeVisible();
});

test('report choices enforce both evidence and text limits before submission',async({page})=>{
  await fixture(page);
  const cards=Array.from({length:21},(_,i)=>({...card,id:i+1,quote:'文'.repeat(2100)}));
  await page.route('**/research/projects/1/evidence',r=>r.fulfill({json:{code:0,message:'OK',data:cards}}));
  await page.goto('/#/workspaces/1/reports');
  const choices=page.locator('.reports .choice input');
  for(let i=0;i<20;i++)await choices.nth(i).check();
  await expect(choices.nth(20)).toBeDisabled();
  await expect(page.getByRole('button',{name:'生成研究报告'})).toBeDisabled();
  await choices.nth(19).uncheck();await choices.nth(18).uncheck();
  await expect(choices.nth(20)).toBeEnabled();
  await expect(page.getByRole('button',{name:'生成研究报告'})).toBeEnabled();
});


test('workspace cards stay equal and their settings dialog fits desktop and mobile',async({page})=>{
  await fixture(page);
  const projects=[
    {...project,id:1,name:'短标题',question:'短问题'},
    {...project,id:2,name:'跨视频研究项目'.repeat(7),question:'这个项目的研究问题需要分行完整显示。'.repeat(18)},
    {...project,id:3,name:'第三个项目',question:'待核验的资料'}
  ].map(item=>({...item,archived:false,version:0}));
  await page.route('**/research/projects',route=>route.fulfill({json:{code:0,message:'OK',data:projects}}));
  await page.goto('/#/workspaces');
  const cards=page.locator('.workspace-entry');
  await expect(cards).toHaveCount(3);
  for(const viewport of [{width:1195,height:774},{width:768,height:900},{width:375,height:667}]){
    await page.setViewportSize(viewport);
    const sizes=await cards.evaluateAll(nodes=>nodes.map(el=>[el.offsetWidth,el.offsetHeight]));
    expect(Math.max(...sizes.map(s=>s[0]))-Math.min(...sizes.map(s=>s[0]))).toBeLessThanOrEqual(1);
    expect(new Set(sizes.map(s=>s[1])).size).toBe(1);
    const trigger=page.getByRole('button',{name:'项目设置',exact:true}).nth(1);
    await trigger.click();
    const dialog=page.getByRole('dialog',{name:'项目设置'});
    await expect(dialog.getByLabel('研究问题')).toHaveValue(projects[1].question);
    const geometry=await dialog.evaluate(el=>{
      const rect=el.getBoundingClientRect();
      const field=el.querySelector('textarea');
      return {width:rect.width,left:rect.left,right:rect.right,
        field:field.offsetWidth,overflow:el.scrollWidth-el.clientWidth};
    });
    expect(geometry.left).toBeGreaterThanOrEqual(0);
    expect(geometry.right).toBeLessThanOrEqual(viewport.width);
    expect(geometry.overflow).toBeLessThanOrEqual(1);
    expect(geometry.field).toBeGreaterThan(geometry.width*.8);
    await dialog.getByLabel('项目名称').fill('未保存的改动');
    await page.keyboard.press('Escape');
    await expect(dialog).toHaveCount(0);
    await expect(trigger).toBeFocused();
    await expect(cards.nth(1)).toContainText(projects[1].name);
  }
  const updated='修订后的研究问题';
  await page.route('**/research/projects/2',route=>{
    expect(route.request().postDataJSON().details.question).toBe(updated);
    return route.fulfill({json:{code:0,message:'OK',data:{...projects[1],question:updated,version:1}}});
  });
  await page.getByRole('button',{name:'项目设置',exact:true}).nth(1).click();
  const dialog=page.getByRole('dialog',{name:'项目设置'});
  await dialog.getByLabel('研究问题').fill(updated);
  await dialog.getByRole('button',{name:'保存设置'}).click();
  await expect(dialog).toHaveCount(0);
  await expect(cards.nth(1)).toContainText(updated);
});

test('reader keeps suggestions with the selected quote and transfers an existing source without starting a report',async({page})=>{
  await fixture(page);
  const writes=[];
  page.on('request',r=>{if(r.method()==='POST')writes.push(new URL(r.url()).pathname);});
  await page.goto('/#/videos/1/read');
  await expect(page.getByRole('tab',{name:'分片原文',exact:true})).toHaveAttribute('aria-selected','true');
  const transcript=page.getByRole('tab',{name:'分片原文',exact:true});
  await transcript.focus();
  await page.keyboard.press('ArrowRight');
  await expect(page.getByRole('tabpanel',{name:'视频结论与摘要'})).toBeVisible();
  await page.keyboard.press('Home');
  await expect(transcript).toBeFocused();
  await expect(page.getByRole('region',{name:'推荐问题'})).toHaveCount(0);
  await page.getByRole('button',{name:'就此段提问',exact:true}).first().click();
  await page.getByRole('button',{name:/为什么结论需要保留原文来源/}).click();
  await expect(page.getByRole('textbox',{name:'你的问题'})).toHaveValue('为什么结论需要保留原文来源？');
  await expect(page.getByRole('textbox',{name:'提问范围'})).toHaveValue(quote);
  await page.keyboard.press('Escape');
  await page.getByRole('button',{name:'带入工作区生成研报 →'}).click();
  await page.getByRole('button',{name:'进入报告交付',exact:true}).click();
  await expect(page).toHaveURL(/workspaces\/1\/reports$/);
  expect(writes).toEqual([]);
});

test('subtitles and analysis presets stay editable and never submit on selection',async({page})=>{
  await fixture(page);
  const writes=[];
  page.on('request',r=>{if(r.method()==='POST')writes.push(new URL(r.url()).pathname);});
  await page.route('**/media/1/reading',async route=>{
    await route.fulfill({json:{code:0,message:'OK',data:{media,sourceVersion:'v2',legacyAnalysis:'旧稿',chapters:[],
      subtitles:{revision:2,version:'v2',filename:'lesson.srt',cues:[{text:'外挂字幕测试句',startMs:1000,endMs:2000}]}}}});
  });
  await page.goto('/#/videos/1/read');
  await expect(page.locator('.reader-badge')).toHaveText('待重新分析');
  await page.getByRole('button',{name:'外挂字幕',exact:true}).click();
  await expect(page.locator('.reader-subtitles')).toContainText('外挂字幕测试句');
  await page.getByRole('tab',{name:'视频结论与摘要'}).click();
  await page.getByRole('button',{name:'导入字幕 (SRT/VTT)'}).click();
  await expect(page.getByRole('dialog',{name:'导入字幕'})).toBeVisible();
  await page.keyboard.press('Escape');
  await page.getByRole('button',{name:'AI 深度分析 / 生成笔记'}).click();
  await page.getByRole('button',{name:'学习笔记',exact:true}).click();
  const goal=page.getByRole('textbox',{name:'分析目标'});
  await expect(goal).toHaveValue(/解题方法/);
  await goal.fill('聚焦课堂例题');
  await expect(page.getByRole('button',{name:'学习笔记',exact:true})).toHaveAttribute('aria-pressed','true');
  expect(writes).toEqual([]);
  let posted;
  await page.route('**/analysis/ai?**',r=>{
    posted=Object.fromEntries(new URL(r.request().url()).searchParams);
    return r.fulfill({status:422,json:{code:422,message:'fixture stop',data:null}});
  });
  await page.getByRole('button',{name:'开始分析'}).click();
  await expect.poll(()=>posted).toEqual({id:'1',goal:'聚焦课堂例题',mode:'LEARNING'});
});

test('basic reanalysis submits the current goal and restores an active task on repeat',async({page})=>{
  await fixture(page);
  let active=false;
  const writes=[];
  await page.route('**/analysis/analysis-status?**',r=>r.fulfill({json:{code:0,message:'OK',data:{state:active?'PROCESSING':'NOT_STARTED'}}}));
  await page.route('**/analysis/ai?**',r=>{
    writes.push(Object.fromEntries(new URL(r.request().url()).searchParams));
    return r.fulfill({status:202,json:{code:0,message:'OK',data:null}});
  });
  await page.goto('/#/videos/1/read');
  await page.getByRole('button',{name:'重新分析',exact:true}).click();
  await expect.poll(()=>writes.length).toBe(1);
  expect(writes[0]).toMatchObject({id:'1',mode:'GENERAL'});
  expect(writes[0].goal).toBeTruthy();
  active=true;
  await page.getByRole('button',{name:'关闭分析面板'}).click();
  await page.getByRole('button',{name:'重新分析',exact:true}).click();
  await expect(page.locator('.agent-running')).toBeVisible();
  expect(writes).toHaveLength(1);
});
