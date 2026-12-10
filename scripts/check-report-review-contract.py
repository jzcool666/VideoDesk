# 通过 HTTP 提交人工修订和确认，比较并发保存时的版本结果；测试报告和数据单独创建。
"""Opt-in isolated HTTP fixtures. No paid model calls and no existing reports modified."""
from local_runtime import local_container

import concurrent.futures
import copy
import ipaddress
import json
from pathlib import Path
import secrets
import subprocess
import sys
import urllib.error
import urllib.request
import uuid

if sys.argv[1:] != ['--local-fixtures']:
    raise SystemExit('Run in WSL: python3 scripts/check-report-review-contract.py --local-fixtures')
settings={}
for line in (Path(__file__).resolve().parents[1]/'.env').read_text(encoding='utf-8-sig').splitlines():
    key,sep,value=line.partition('=')
    if sep and key in ('SERVER_ADDRESS','SERVER_PORT'): settings[key]=value.strip()
host=settings.get('SERVER_ADDRESS','127.0.0.1')
if host not in subprocess.check_output(['hostname','-I'],text=True).split()+['127.0.0.1'] or not ipaddress.ip_address(host).is_private:
    raise SystemExit('This runner only targets the local WSL backend')
base=f"http://{host}:{settings.get('SERVER_PORT','9090')}"
def sql(query):
    return subprocess.run(['docker','exec','-i',local_container('mysql'),'sh','-c',
        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --batch --skip-column-names "${MYSQL_DATABASE:-videodesk}"'],
        input=query,text=True,capture_output=True,check=True).stdout.strip()
def quoted(value):
    return "CONVERT(0x"+json.dumps(value,ensure_ascii=False).encode().hex()+" USING utf8mb4)"
def request(method,path,token=None,body=None):
    headers={'Content-Type':'application/json'}
    if token: headers['Authorization']='Bearer '+token
    req=urllib.request.Request(base+path,data=None if body is None else json.dumps(body).encode(),headers=headers,method=method)
    try:
        with urllib.request.urlopen(req,timeout=30) as r:
            raw=r.read().decode();data=json.loads(raw)['data'] if 'application/json' in r.headers.get('Content-Type','') else raw
            return r.status,data
    except urllib.error.HTTPError as e: return e.code,None
def expect(expected,result,label):
    assert result[0]==expected,(label,result[0],expected)
    print('PASS '+label,flush=True)
    return result[1]

accounts=[];project=media=report=None
try:
    for i in range(2):
        body={'username':'review_'+uuid.uuid4().hex[:12],'password':secrets.token_urlsafe(24),'nickname':'Review fixture'}
        assert request('POST','/user/register',body=body)[0]==200
        accounts.append(request('POST','/user/login',body=body)[1])
    token,other=[a['token'] for a in accounts];user=accounts[0]['userInfo']['id']
    project=expect(200,request('POST','/research/projects',token,{'name':'Isolated review fixture','question':'Fixture only'}),'create isolated project')['id']
    media=int(sql(f"INSERT INTO media_files(user_id,filename,status,file_path) VALUES({user},'review-fixture.mp4','COMPLETED','local-review-fixture'); SELECT LAST_INSERT_ID();"))
    card={'id':77,'projectId':project,'mediaId':media,'startMs':0,'endMs':60000,'source':'ASR','quote':'<script>quote</script>','quoteHash':'a'*64,'note':'Fixture note','tag':'fixture','confirmed':True,'version':0,'createdAt':'2026-11-03T00:00:00'}
    snapshot={'schemaVersion':1,'projectName':'Fixture','question':'Fixture only','evidence':[{'card':card,'filename':'<img src=x>.mp4'}]}
    draft={'title':'<script>title</script>','sections':[{'heading':'Findings','claims':[{'text':'<script>claim</script>','evidenceIds':[77]}]}],'limitations':['Synthetic fixture only']}
    report=int(sql(f"INSERT INTO research_reports(project_id,request_key,request_hash,snapshot_json,status,result_json,model_name) VALUES({project},'{uuid.uuid4()}','{'a'*64}',{quoted(snapshot)},'COMPLETED',{quoted(draft)},'synthetic-fixture'); SELECT LAST_INSERT_ID();"))
    path=f'/research/projects/{project}/reports/{report}'
    for suffix in ('/revisions','/revisions/1','/revisions/1/markdown','/revisions/1/html','/html'):
        expect(401,request('GET',path+suffix),'anonymous '+suffix+' rejected')
        expect(404,request('GET',path+suffix,other),'foreign '+suffix+' rejected')
    edit={'baseRevision':0,'content':draft,'note':'Synthetic review'}
    expect(404,request('POST',path+'/revisions',other,edit),'foreign edit rejected')
    for changed in ({'baseRevision':None},{'note':' '},{'baseRevision':0.9}):
        expect(400,request('POST',path+'/revisions',token,{**edit,**changed}),'invalid edit metadata rejected')
    for ids in ([],[999],[77.7],[None]):
        bad=copy.deepcopy(edit);bad['content']['sections'][0]['claims'][0]['evidenceIds']=ids
        expect(400,request('POST',path+'/revisions',token,bad),'invalid citation rejected '+str(ids))
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        results=list(pool.map(lambda _:request('POST',path+'/revisions',token,edit),range(4)))
    assert sorted(s for s,_ in results)==[200,409,409,409],results
    print('PASS HTTP concurrent edits: one success, three conflicts',flush=True)
    expect(400,request('POST',path+'/confirm',token,{'baseRevision':1,'checked':False,'note':'fixture'}),'explicit acknowledgement required')
    expect(400,request('POST',path+'/confirm',token,{'baseRevision':1,'checked':True,'note':' '}),'confirmation note required')
    confirm={'baseRevision':1,'checked':True,'note':'Synthetic automated check, not owner review'}
    expect(404,request('POST',path+'/confirm',other,confirm),'foreign confirmation rejected')
    confirmed=expect(200,request('POST',path+'/confirm',token,confirm),'confirm saved version')
    assert confirmed['number']==2 and confirmed['status']=='CONFIRMED'
    expect(409,request('POST',path+'/confirm',token,confirm),'replayed confirmation conflicts')
    html=expect(200,request('GET',path+'/revisions/2/html',token),'confirmed HTML export')
    assert '<script>' not in html and '<img src=x>' not in html and 'href="#evidence-77"' in html
    assert '人工修订版本 2' in html and '账户所有者已标记核验' in html
    md=expect(200,request('GET',path+'/revisions/2/markdown',token),'confirmed Markdown export')
    assert '<script>' not in md and '[证据 #77](#evidence-77)' in md
    changed=copy.deepcopy(draft);changed['title']='Corrected title'
    expect(200,request('POST',path+'/revisions',token,{'baseRevision':2,'content':changed,'note':'Later correction'}),'revise confirmed version')
    detail=expect(200,request('GET',path,token),'reload latest detail')
    assert detail['result']==draft and detail['snapshot']==snapshot
    assert detail['review']['number']==3 and detail['review']['status']=='DRAFT'
    history=expect(200,request('GET',path+'/revisions',token),'history reload')
    assert [r['number'] for r in history]==[3,2,1]
    old=expect(200,request('GET',path+'/revisions/2',token),'confirmed history preserved')
    assert old['content']==draft and old['status']=='CONFIRMED'
    expect(404,request('GET',path+'/revisions/999',token),'missing revision rejected')
    print('ALL REPORT REVIEW HTTP CHECKS PASSED',flush=True)
finally:
    if report:
        sql(f'DELETE FROM research_report_revisions WHERE report_id={report}; DELETE FROM research_report_media WHERE report_id={report}; DELETE FROM research_reports WHERE id={report};')
    if project: sql(f'DELETE FROM research_projects WHERE id={project};')
    if media: sql(f'DELETE FROM media_files WHERE id={media};')
    for account in accounts:
        request('POST','/user/logout',account['token'])
        sql(f"DELETE FROM users WHERE id={int(account['userInfo']['id'])};")
