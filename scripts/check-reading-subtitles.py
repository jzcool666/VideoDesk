# 用临时资料导入并替换字幕，通过 HTTP 检查时间、内容和版本冲突怎样反馈给阅读页。
"""Disposable local subtitle contracts. No paid model calls or real media changes."""
from local_runtime import local_container

from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import runpy
import secrets
import sys
import uuid

if sys.argv[1:]!=['--local-fixtures']:raise SystemExit('Use --local-fixtures')
root=Path(__file__).resolve().parents[1]
f=runpy.run_path(str(root/'scripts/check-reading-vision.py'));f['load_environment']()
api,ok,sql,literal=f['api'],f['ok'],f['sql'],f['literal']
accounts=[];mid=project=None
try:
    reports=sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    for _ in range(2):
        account={'username':'subtitle_'+uuid.uuid4().hex[:12],'password':secrets.token_urlsafe(24),'nickname':'Subtitle contract'}
        ok(api('/user/register',body=account,method='POST'));accounts.append(ok(api('/user/login',body=account,method='POST')))
    owner,other=[a['token'] for a in accounts];user=int(accounts[0]['userInfo']['id'])
    mid=int(sql(f"INSERT INTO media_files(user_id,filename,status,file_path) VALUES({user},'subtitle-contract.mp4','COMPLETED','local-subtitle-contract');SELECT LAST_INSERT_ID();"))
    context=json.dumps({'source':'local-subtitle-contract','userGoal':'','segments':[{'startMs':0,'endMs':60000,'transcript':'Original ASR','ocrTexts':[],'evidenceFrames':[]}]})
    sql(f"INSERT INTO agent_checkpoints(media_id,checkpoint_key,stage,payload) VALUES({mid},'media:context','CONTEXT_COMPLETED',{literal(context)});")
    path=f'/media/{mid}/reading/subtitles';reading=f'/media/{mid}/reading'
    original=ok(api(reading,owner))
    ok(api(path),401);ok(api(path,other),403)
    body={'filename':'sample.srt','content':'1\n00:00:01,250 --> 00:00:03,750\n原始字幕\n','baseRevision':0}
    ok(api(path,other,body,'POST'),404)
    first=ok(api(path,owner,body,'POST'));assert first['revision']==1 and first['cues'][0]['startMs']==1250
    assert ok(api(path,owner,body,'POST'))['revision']==1
    changed=ok(api(reading,owner));assert changed['sourceVersion']!=original['sourceVersion'] and changed['chapters']==original['chapters']
    assert sql(f"SELECT payload FROM agent_checkpoints WHERE media_id={mid} AND checkpoint_key='media:context';")==context
    print('PASS owned SRT import, exact times, idempotence, independent version and unchanged ASR',flush=True)
    ok(api(path,owner,{**body,'content':'bad'},'POST'),400)
    ok(api(path,owner,{**body,'filename':'bad.exe'},'POST'),400)
    ok(api(path,owner,{**body,'content':'x'*500001},'POST'),400)
    for source in ('ASR','FRAME'):
        ok(api(f'/media/{mid}/reading/questions',owner,{'sourceVersion':changed['sourceVersion'],'chapterId':'subtitle-0','source':source,
              'quote':'原始字幕','question':'What?','requestId':str(uuid.uuid4()),'retry':False,'attempt':0},'POST'),400)
    ok(api(f'/media/{mid}/reading/suggestions',owner,{'sourceVersion':original['sourceVersion'],'retry':False,'attempt':0},'POST'),409)
    project=ok(api('/research/projects',owner,{'name':'Subtitle contract','question':'Source version guard'},'POST'))['id']
    ok(api(f'/research/projects/{project}/media',owner,{'mediaId':mid},'POST'))
    evidence={'mediaId':mid,'startMs':1250,'endMs':3750,'source':'SUBTITLE','quote':'原始字幕','subtitleVersion':first['version']}
    ok(api(f'/research/projects/{project}/evidence',owner,{**evidence,'subtitleVersion':'stale'},'POST'),400)
    card=ok(api(f'/research/projects/{project}/evidence',owner,evidence,'POST'))
    assert not card['confirmed'] and card['sourceVersion']==first['version']
    variants=[{'filename':'a.vtt','content':'WEBVTT\n\na\n00:04.200 --> 00:05.800\n字幕A','baseRevision':1},
              {'filename':'b.srt','content':'1\n00:00:06,200 --> 00:00:07,800\n字幕B','baseRevision':1}]
    with ThreadPoolExecutor(2) as pool:results=list(pool.map(lambda b:api(path,owner,b,'POST'),variants))
    assert sorted(r[0] for r in results)==[200,409]
    current=ok(api(path,owner));assert current['revision']==2
    ok(api(f'/research/projects/{project}/evidence',owner,evidence,'POST'),400)
    saved=ok(api(f'/research/projects/{project}/evidence',owner))[0]
    assert saved['quote']==card['quote'] and saved['sourceVersion']==card['sourceVersion']
    print('PASS VTT/SRT concurrency CAS, stale source rejection and immutable prior evidence',flush=True)
    reset=ok(api(path,owner,{'filename':'','content':'','baseRevision':2},'POST'));assert not reset['cues']
    assert ok(api(reading,owner))['sourceVersion']==original['sourceVersion']
    assert reports==sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    print('PASS disable subtitles restores original reading identity; frozen reports unchanged',flush=True)
finally:
    if project:
        sql(f'DELETE FROM research_evidence WHERE project_id={int(project)};DELETE FROM research_project_media WHERE project_id={int(project)};DELETE FROM research_projects WHERE id={int(project)};')
    if mid:
        subprocess=f['subprocess']
        subprocess.run(['docker','exec',local_container('redis'),'sh','-c','REDISCLI_AUTH="$REDIS_PASSWORD" exec redis-cli "$@"','redis-cli','DEL',f'videodesk:agent:checkpoint:{mid}'],capture_output=True,check=True)
        sql(f'DELETE FROM agent_checkpoints WHERE media_id={int(mid)};DELETE FROM media_files WHERE id={int(mid)};')
    for account in accounts:
        api('/user/logout',account['token'],method='POST');sql(f'DELETE FROM users WHERE id={int(account["userInfo"]["id"])};')
    print('Cleaned only isolated subtitle fixtures',flush=True)
