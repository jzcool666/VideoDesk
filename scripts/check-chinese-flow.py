# 对中文样例视频分阶段验收。
# start 提交分析，status 查进度，finish 继续核验问答和报告；可先看各函数了解哪些步骤会调用模型。
"""Explicit local real-video acceptance. --start invokes analysis; --finish invokes QA/report.

The public Mandarin sample must already be in .local/samples/mandarin-culture-interview.webm.
Generated records belong only to this disposable test account; credentials stay ignored.
"""
import json
import os
from pathlib import Path
import runpy
import secrets
import subprocess
import sys
import time
import urllib.parse
import uuid

ROOT=Path(__file__).resolve().parents[1]
support=runpy.run_path(str(ROOT/'scripts/check-reading-vision.py'))
support['load_environment']()
api,ok,sql=support['api'],support['ok'],support['sql']
STATE=ROOT/'.local/chinese-flow-fixture.json'

def save(s): STATE.write_text(json.dumps(s,ensure_ascii=False),encoding='utf-8')
def state(): return json.loads(STATE.read_text())
def start():
    if STATE.exists(): raise SystemExit('Fixture already exists; inspect status instead of resubmitting')
    account={'username':'mandarin_'+uuid.uuid4().hex[:12],'password':secrets.token_urlsafe(24),'nickname':'中文全流程验收'}
    ok(api('/user/register',body=account,method='POST'))
    login=ok(api('/user/login',body=account,method='POST'))
    s={'account':account,'login':login,'media':None,'project':None,'report':None,
       'goal':'概括这段中文采访中学习中文的动机和文化体验，区分原视频事实与合理推断，不补充外部资料。',
       'reportsBefore':sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')}
    save(s)
    source=ROOT/'.local/samples/mandarin-culture-interview.webm'
    target=source.with_suffix('.mp4')
    ffmpeg=ROOT/'.local/tools/ffmpeg-master-latest-linux64-gpl/bin/ffmpeg'
    if not target.exists():
        subprocess.run([str(ffmpeg),'-hide_banner','-loglevel','error','-y','-i',str(source),'-vf','scale=-2:480',
                        '-c:v','libx264','-preset','fast','-crf','25','-c:a','aac','-movflags','+faststart',str(target)],check=True)
    host=os.environ.get('SERVER_ADDRESS','127.0.0.1')
    response=subprocess.run(['curl','-fsS','--max-time','90','-H','Authorization: Bearer '+login['token'],
                            '-F','file=@'+str(target),f'http://{host}:9090/media/upload'],capture_output=True,text=True,check=True)
    s['media']=json.loads(response.stdout)['data']['id'];save(s)
    query=urllib.parse.urlencode({'id':s['media'],'goal':s['goal'],'mode':'GENERAL'})
    result=api('/analysis/ai?'+query,login['token'],method='POST')
    assert result[0] in (200,202),result[0]
    print('Started real Mandarin upload/ASR/OCR/analysis:',s['media'],flush=True)

def status():
    s=state();query=urllib.parse.urlencode({'id':s['media'],'goal':s['goal'],'mode':'GENERAL'})
    result=ok(api('/analysis/analysis-status?'+query,s['login']['token']))
    print(json.dumps({'state':result['state'],'message':result.get('message'),'timing':result.get('timing')},ensure_ascii=False),flush=True)
    return result

def finish():
    s=state();token=s['login']['token'];mid=s['media']
    assert status()['state']=='COMPLETED','Analysis must complete before paid QA/report calls'
    doc=ok(api(f'/media/{mid}/reading',token));s['document']=doc;save(s)
    chapter=next(c for c in doc['chapters'] if c['transcript'])
    assert any('\u4e00'<=c<='\u9fff' for c in chapter['transcript'])
    print('PASS real Mandarin ASR and persisted reading context',flush=True)
    if not s['project']:
        s['project']=ok(api('/research/projects',token,{'name':'中文视频全流程验收','question':'受访者为何学习中文，视频呈现哪些文化体验？'},'POST'))['id'];save(s)
        ok(api(f'/research/projects/{s["project"]}/media',token,{'mediaId':mid},'POST'))
    endpoint=f'/media/{mid}/reading/questions'
    if 'questionRequest' not in s:
        s['questionRequest']=str(uuid.uuid4());save(s)
    body={'sourceVersion':doc['sourceVersion'],'chapterId':chapter['id'],'source':'ASR','quote':chapter['transcript'],
          'question':'受访者为什么学习中文？请仅依据这段原文回答。','requestId':s['questionRequest'],'retry':False,'attempt':0}
    job=ok(api(endpoint,token,body,'POST'),202) if not ok(api(endpoint+'?version='+doc['sourceVersion'],token)) else ok(api(endpoint+'?version='+doc['sourceVersion'],token))[0]
    for _ in range(40):
        history=ok(api(endpoint+'?version='+doc['sourceVersion'],token));job=history[0]
        if job['status'] in ('COMPLETED','FAILED'):break
        time.sleep(3)
    assert job['status']=='COMPLETED',job.get('error')
    assert job['answer']['citations'];s['answer']=job;save(s)
    print('PASS real source-bound Mandarin answer',flush=True)
    if 'evidence' not in s:
        evidence=ok(api(f'/research/projects/{s["project"]}/evidence',token,{'mediaId':mid,'startMs':chapter['startMs'],'endMs':chapter['endMs'],
                       'source':'ASR','quote':job['answer']['citations'][0]['quote']},'POST'))
        s['evidence']=ok(api(f'/research/projects/{s["project"]}/evidence/{evidence["id"]}/edit',token,
                    {'version':evidence['version'],'note':'自动化链路验收，非用户研究结论；仅核对引用与识别原文一致。','tag':'验收测试','confirmed':True},'POST'));save(s)
    if not s['report']:
        s['report']=ok(api(f'/research/projects/{s["project"]}/reports',token,{'requestKey':str(uuid.uuid4()),
            'evidence':[{'id':s['evidence']['id'],'version':s['evidence']['version']}]},'POST'),202)['id'];save(s)
    path=f'/research/projects/{s["project"]}/reports/{s["report"]}'
    for _ in range(60):
        report=ok(api(path,token))
        if report['task']['status'] in ('COMPLETED','FAILED'):break
        time.sleep(3)
    assert report['task']['status']=='COMPLETED',report['task'].get('errorMessage')
    s['reportDetail']=report;save(s)
    host=os.environ.get('SERVER_ADDRESS','127.0.0.1')
    for suffix,extension in (('markdown','md'),('html','html')):
        output=ROOT/f'.local/chinese-flow-report.{extension}'
        subprocess.run(['curl','-fsS','--max-time','30','-H','Authorization: Bearer '+token,
            f'http://{host}:9090'+path+'/'+suffix,'-o',str(output)],check=True)
        assert output.stat().st_size>100
    assert s['reportsBefore']==sql(f'SELECT id,SHA2(snapshot_json,256) FROM research_reports WHERE id<>{int(s["report"])} ORDER BY id;')
    print('PASS real report with frozen citation and actual Markdown/HTML downloads; previous reports unchanged',flush=True)

def cleanup():
    s=state();token=s['login']['token'];user=int(s['login']['userInfo']['id'])
    assert s['account']['username'].startswith('mandarin_')
    assert sql(f'SELECT username FROM users WHERE id={user};')==s['account']['username']
    ids=','.join(str(int(s[key])) for key in ('media','sentenceMedia','fullMedia') if s.get(key))
    s['retainedTokenMetadata']={
        'questions':sql(f'SELECT media_id,model_name,input_tokens,output_tokens,attempt_count FROM reading_questions WHERE media_id IN ({ids}) ORDER BY id;'),
        'suggestions':sql(f'SELECT media_id,model_name,input_tokens,output_tokens,attempt_count FROM reading_suggestions WHERE media_id IN ({ids}) ORDER BY id;'),
        'reports':sql(f'SELECT model_name,input_tokens,output_tokens,attempt_count FROM research_reports WHERE project_id={int(s["project"])} ORDER BY id;') if s['project'] else ''}
    if s['project']:
        pid=int(s['project'])
        sql(f'DELETE FROM research_report_revisions WHERE report_id IN (SELECT id FROM research_reports WHERE project_id={pid});'
            f'DELETE FROM research_report_media WHERE report_id IN (SELECT id FROM research_reports WHERE project_id={pid});'
            f'DELETE FROM research_reports WHERE project_id={pid};DELETE FROM research_evidence WHERE project_id={pid};'
            f'DELETE FROM research_project_media WHERE project_id={pid};DELETE FROM research_projects WHERE id={pid};')
    for mid in {int(s[key]) for key in ('media','sentenceMedia','fullMedia') if s.get(key)}:
        ok(api(f'/media/delete?id={mid}',token,method='DELETE'))
    ok(api('/user/logout',token,method='POST'));sql(f'DELETE FROM users WHERE id={user};')
    assert s['reportsBefore']==sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    verification={k:v for k,v in s.items() if k not in ('account','login')}
    (ROOT/'.local/chinese-flow-verification.json').write_text(json.dumps(verification,ensure_ascii=False,indent=2))
    STATE.unlink()
    print('Cleaned disposable Chinese-flow account, sources, project and reports; local verification artifacts retained',flush=True)

if __name__=='__main__':
    action={'--start':start,'--status':status,'--finish':finish,'--cleanup':cleanup}.get(' '.join(sys.argv[1:]))
    if not action:raise SystemExit('Use --start | --status | --finish | --cleanup (paid calls are explicit)')
    action()
