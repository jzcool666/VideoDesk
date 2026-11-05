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
  await expect(page.getByText('新的演示会话',{exact:true})).toBeVisible();
});
