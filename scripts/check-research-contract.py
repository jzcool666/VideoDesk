# 用测试项目关联视频、采纳及编辑证据，再查接口与数据库结果，可以对照 ResearchController 的完整业务路径。
from local_runtime import local_container
import concurrent.futures
import json
import secrets
import subprocess
import urllib.request
import urllib.error
import uuid
from pathlib import Path
import sys
import ipaddress

if sys.argv[1:] != ['--run-local-fixtures']:
    raise SystemExit('Usage in WSL: python3 scripts/check-research-contract.py --run-local-fixtures (creates and removes isolated local test fixtures)')
settings={}
for line in (Path(__file__).resolve().parents[1]/'.env').read_text(encoding='utf-8-sig').splitlines():
    key,separator,value=line.partition('=')
    if separator and key in ('SERVER_ADDRESS','SERVER_PORT'): settings[key]=value.strip()
host=settings.get('SERVER_ADDRESS','127.0.0.1')
local_addresses=subprocess.check_output(['hostname','-I'],text=True).split()+['127.0.0.1']
if host not in local_addresses or not ipaddress.ip_address(host).is_private:
    raise SystemExit('This fixture runner only targets the local WSL backend')
BASE=f"http://{host}:{settings.get('SERVER_PORT','9090')}"
def sql(text):
    completed=subprocess.run(['docker','exec','-i',local_container('mysql'),'sh','-c',
        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --batch --skip-column-names "${MYSQL_DATABASE:-videodesk}"'],
        input=text,text=True,capture_output=True,check=True)
    return completed.stdout.strip()

def request(method,path,token=None,body=None):
    headers={'Content-Type':'application/json'}
    if token: headers['Authorization']='Bearer '+token
    req=urllib.request.Request(BASE+path,data=json.dumps(body).encode() if body is not None else None,headers=headers,method=method)
    try:
        with urllib.request.urlopen(req,timeout=30) as r:return r.status,json.load(r)['data']
    except urllib.error.HTTPError as e:
        return e.code,None

def expect(status, actual, label):
    assert actual==status,(label,actual,status)
    print('PASS '+label,flush=True)

accounts=[]
project=None
media=None
suffix=uuid.uuid4().hex[:10]
for index in range(2):
    body={'username':f'contract_{suffix}_{index}','password':secrets.token_urlsafe(24),'nickname':'Contract test'}
    expect(200,request('POST','/user/register',body=body)[0],'register test account '+str(index))
    status,data=request('POST','/user/login',body=body)
    assert status==200
    accounts.append(data)
owner,other=accounts[0]['token'],accounts[1]['token']
user=int(accounts[0]['userInfo']['id'])
try:
    expect(401,request('GET','/research/projects')[0],'anonymous request rejected')
    expect(400,request('POST','/research/projects',owner,{'name':' ','question':'valid'})[0],'blank project rejected')
    status,project=request('POST','/research/projects',owner,{'name':'Contract fixture '+suffix,'question':'Verify persistence and boundaries'})
    assert status==200
    pid=project['id']; prefix=f'/research/projects/{pid}'
    expect(404,request('GET',prefix+'/evidence',other)[0],'other user cannot read project')
    # An isolated, fake media source and synthetic transcript. No paid model calls.
    media=int(sql(f"INSERT INTO media_files(user_id,filename,status,file_path) VALUES({user},'contract-{suffix}.mp4','COMPLETED','http://127.0.0.1/contract-fixture-{suffix}'); SELECT LAST_INSERT_ID();"))
    context={'source':'contract-fixture','userGoal':'','segments':[{'startMs':0,'endMs':60000,'transcript':'Original interview evidence for concurrency validation.','ocrTexts':['ORIGINAL OCR'],'evidenceFrames':[]}]}
    payload=json.dumps(context).replace("'","''")
    sql(f"INSERT INTO agent_checkpoints(media_id,checkpoint_key,stage,payload) VALUES({media},'media:context','VIDEO_CONTEXT','{payload}');")
    adoption={'mediaId':media,'startMs':0,'endMs':60000,'source':'ASR','quote':'Original interview evidence'}
    expect(409,request('POST',prefix+'/evidence',owner,adoption)[0],'unlinked video rejected')
    expect(404,request('POST',prefix+'/media',other,{'mediaId':media})[0],'other user cannot mutate project')
    _,other_project=request('POST','/research/projects',other,{'name':'Other owner fixture '+suffix,'question':'Ownership boundary'})
    expect(403,request('POST',f"/research/projects/{other_project['id']}/media",other,{'mediaId':media})[0],'cannot associate another users video')
    expect(200,request('POST',prefix+'/media',owner,{'mediaId':media})[0],'link owned video')
    expect(200,request('POST',prefix+'/media',owner,{'mediaId':media})[0],'link retry idempotent')
    expect(400,request('POST',prefix+'/evidence',owner,{**adoption,'quote':'Invented evidence'})[0],'invented quote rejected')
    expect(400,request('POST',prefix+'/evidence',owner,{**adoption,'startMs':1})[0],'forged range rejected')
    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
        results=list(pool.map(lambda _:request('POST',prefix+'/evidence',owner,adoption),range(6)))
    assert all(status==200 and data for status,data in results),[(status,bool(data)) for status,data in results]
    ids={data['id'] for _,data in results}
    assert len(ids)==1,ids
    print('PASS six concurrent adoptions return one persisted card',flush=True)
    card=results[0][1]
    report_input={'requestKey':str(uuid.uuid4()),'evidence':[{'id':card['id'],'version':0}]}
    expect(401,request('GET',prefix+'/reports')[0],'anonymous report history rejected')
    expect(404,request('GET',prefix+'/reports',other)[0],'foreign report history rejected')
    expect(409,request('POST',prefix+'/reports',owner,report_input)[0],'unconfirmed report input rejected')
    expect(400,request('POST',prefix+'/reports',owner,{'requestKey':str(uuid.uuid4()),'evidence':[{'id':card['id']}]})[0],'report evidence version required')
    expect(404,request('GET',prefix+'/reports/999999999',owner)[0],'missing report detail rejected')
    assert len(request('GET',prefix+'/evidence',owner)[1])==1
    update={'version':card['version'],'note':'Human interpretation remains separate','tag':'reviewed','confirmed':True}
    expect(400,request('POST',prefix+f"/evidence/{card['id']}/edit",owner,{'note':'missing version','tag':'','confirmed':False})[0],'missing edit version rejected')
    expect(200,request('POST',prefix+f"/evidence/{card['id']}/edit",owner,update)[0],'save confirmation and interpretation')
    expect(409,request('POST',prefix+f"/evidence/{card['id']}/edit",owner,update)[0],'stale edit rejected')
    expect(409,request('DELETE',prefix+f"/evidence/{card['id']}?version=0",owner)[0],'stale delete rejected')
    reread=request('GET',prefix+'/evidence',owner)[1][0]
    assert reread['quote']==adoption['quote'] and reread['note']==update['note'] and reread['confirmed'] and reread['version']==1
    print('PASS persisted original quote remains immutable',flush=True)
    expect(409,request('DELETE',prefix+f'/media/{media}',owner)[0],'referenced media cannot be unlinked')
    expect(409,request('DELETE',f'/media/delete?id={media}',owner)[0],'project media cannot be deleted')
    expect(200,request('DELETE',prefix+f"/evidence/{card['id']}?version=1",owner)[0],'delete current version')
    expect(200,request('DELETE',prefix+f'/media/{media}',owner)[0],'unlink after evidence removed')
    print('ALL RESEARCH CONTRACT CHECKS PASSED',flush=True)
finally:
    if project:
        pid=int(project['id'])
        sql(f'DELETE FROM research_evidence WHERE project_id={pid}; DELETE FROM research_project_media WHERE project_id={pid}; DELETE FROM research_projects WHERE id={pid};')
    if media:
        sql(f'DELETE FROM agent_checkpoints WHERE media_id={media}; DELETE FROM media_files WHERE id={media};')
    user_ids=[int(account['userInfo']['id']) for account in accounts]
    for account in accounts:
        request('POST','/user/logout',account['token'])
    for uid in user_ids:
        sql(f'DELETE FROM research_projects WHERE owner_id={uid}; DELETE FROM users WHERE id={uid};')
