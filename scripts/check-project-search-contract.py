# 建立多种来源状态的测试项目，通过接口检查权限、是否就绪和单个来源失败时的返回值。
"""Local isolated source readiness/authorization checks, without paid model calls."""
from local_runtime import local_container

import json
import ipaddress
from pathlib import Path
import secrets
import subprocess
import sys
import urllib.request
import urllib.error
import uuid

if sys.argv[1:]!=['--local-fixtures']:
    raise SystemExit('Usage in WSL: python3 scripts/check-project-search-contract.py --local-fixtures')
settings={}
for line in (Path(__file__).resolve().parents[1]/'.env').read_text(encoding='utf-8-sig').splitlines():
    key,sep,value=line.partition('=')
    if sep and key in ('SERVER_ADDRESS','SERVER_PORT'):settings[key]=value.strip()
host=settings.get('SERVER_ADDRESS','127.0.0.1')
if host not in subprocess.check_output(['hostname','-I'],text=True).split()+['127.0.0.1'] or not ipaddress.ip_address(host).is_private:
    raise SystemExit('Only local WSL backend allowed')
base=f"http://{host}:{settings.get('SERVER_PORT','9090')}"
def sql(query):
    return subprocess.run(['docker','exec','-i',local_container('mysql'),'sh','-c',
        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --batch --skip-column-names "${MYSQL_DATABASE:-videodesk}"'],
        input=query,text=True,capture_output=True,check=True).stdout.strip()
def request(path,token=None,body=None,method='POST'):
    headers={'Content-Type':'application/json'}
    if token:headers['Authorization']='Bearer '+token
    req=urllib.request.Request(base+path,data=None if body is None else json.dumps(body).encode(),headers=headers,method=method)
    try:
        with urllib.request.urlopen(req,timeout=30) as r:return r.status,json.load(r)['data']
    except urllib.error.HTTPError as e:return e.code,None
def expect(code,result,label):
    assert result[0]==code,(label,result[0],code)
    print('PASS '+label,flush=True)
    return result[1]
accounts=[];project=None;media=[]
try:
    for i in range(2):
        body={'username':'search_'+uuid.uuid4().hex[:12],'password':secrets.token_urlsafe(24),'nickname':'Search fixture'}
        assert request('/user/register',body=body)[0]==200
        accounts.append(request('/user/login',body=body)[1])
    owner,other=[a['token'] for a in accounts];user=int(accounts[0]['userInfo']['id'])
    project=expect(200,request('/research/projects',owner,{'name':'Search contract fixture','question':'Fixture only'}),'create isolated project')['id']
    path=f'/research/projects/{project}'
    for i in range(6):
        mid=int(sql(f"INSERT INTO media_files(user_id,filename,status,file_path) VALUES({user},'search-fixture-{i}.mp4','COMPLETED','local-search-fixture'); SELECT LAST_INSERT_ID();"))
        media.append(mid)
        if i<5:expect(200,request(path+'/media',owner,{'mediaId':mid}),'link source '+str(i))
    # All selected sources lack usable text: NEVER invoke the configured real provider.
    sql(f"INSERT INTO agent_checkpoints(media_id,checkpoint_key,stage,payload) VALUES({media[1]},'media:context','VIDEO_CONTEXT','{{\"source\":\"fixture\",\"segments\":[]}}'),({media[2]},'media:context','VIDEO_CONTEXT','{{');")
    body={'query':'Orion','mediaIds':media[:5]}
    expect(401,request(path+'/search',body=body),'anonymous search rejected')
    expect(404,request(path+'/search',other,body),'foreign project rejected')
    for invalid in ({'query':' '},{'query':'a'*501},{'mediaIds':[]},{'mediaIds':media},{'mediaIds':[None]},{'mediaIds':[-1]},{'mediaIds':[media[0],media[0]]}):
        expect(400,request(path+'/search',owner,{**body,**invalid}),'invalid query or scope rejected')
    expect(409,request(path+'/search',owner,{**body,'mediaIds':[media[0],media[5]]}),'unlinked source rejected for entire request')
    result=expect(200,request(path+'/search',owner,body),'five source readiness snapshot')
    assert len(result['sources'])==5 and not result['hits']
    assert [s['status'] for s in result['sources']]==['NOT_READY','EMPTY','FAILED','NOT_READY','NOT_READY']
    assert all(s['filename'].startswith('search-fixture-') for s in result['sources'])
    print('PASS partial readiness distinguishes not parsed, empty text and read failure',flush=True)
    print('ALL PROJECT SEARCH CONTRACT CHECKS PASSED',flush=True)
finally:
    if project:sql(f'DELETE FROM research_project_media WHERE project_id={project}; DELETE FROM research_projects WHERE id={project};')
    for mid in media:
        sql(f'DELETE FROM agent_checkpoints WHERE media_id={mid}; DELETE FROM media_files WHERE id={mid};')
        subprocess.run(['docker','exec',local_container('redis'),'sh','-c',f'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli DEL videodesk:agent:checkpoint:{mid}'],capture_output=True,check=True)
    for account in accounts:
        request('/user/logout',account['token'])
        sql(f"DELETE FROM users WHERE id={int(account['userInfo']['id'])};")
