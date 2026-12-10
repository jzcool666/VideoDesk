# 通过临时视频与问题验证阅读问答接口。部分分支可显式调用真实模型，普通夹具用于检查状态及来源约束。
"""Isolated local question contracts; --live-model-fixture makes one explicit paid call."""
from local_runtime import local_container

from concurrent.futures import ThreadPoolExecutor
import ipaddress
import json
from pathlib import Path
import secrets
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid

if sys.argv[1:] not in (['--local-fixtures'], ['--live-model-fixture']):
    raise SystemExit('Use --local-fixtures (worker paused) or --live-model-fixture (one real model call)')
live = sys.argv[1] == '--live-model-fixture'
processes = subprocess.check_output(['ps', '-eo', 'args'], text=True)
backends = [line for line in processes.splitlines() if line.startswith('java ') and 'videodesk-server-0.0.1-SNAPSHOT.jar' in line]
if not backends or (not live and not all('--reading.questions.worker-enabled=false' in line for line in backends)):
    raise SystemExit('Local contracts require an explicitly paused reading questions worker')
if live and any('--reading.questions.worker-enabled=false' in line for line in backends):
    raise SystemExit('Live fixture requires the normal questions worker')
settings = {}
for line in (Path(__file__).resolve().parents[1] / '.env').read_text(encoding='utf-8-sig').splitlines():
    key, sep, value = line.partition('=')
    if sep and key in ('SERVER_ADDRESS', 'SERVER_PORT'):
        settings[key] = value.strip()
host = settings.get('SERVER_ADDRESS', '127.0.0.1')
if host not in subprocess.check_output(['hostname', '-I'], text=True).split() + ['127.0.0.1'] or not ipaddress.ip_address(host).is_private:
    raise SystemExit('Only the local WSL backend is allowed')
base = f"http://{host}:{settings.get('SERVER_PORT', '9090')}"


def sql(query):
    return subprocess.run(['docker', 'exec', '-i', local_container('mysql'), 'sh', '-c',
        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --batch --skip-column-names "${MYSQL_DATABASE:-videodesk}"'],
        input=query, text=True, capture_output=True, check=True).stdout.strip()


def literal(value):
    return 'CONVERT(0x' + value.encode().hex() + ' USING utf8mb4)'


def clear_fixture_context(media):
    subprocess.run(['docker','exec',local_container('redis'),'sh','-c',
        'REDISCLI_AUTH="$REDIS_PASSWORD" exec redis-cli "$@"','redis-cli','DEL',f'videodesk:agent:checkpoint:{media}'],
        check=True,capture_output=True,text=True)


def request(path, token=None, body=None, method='GET'):
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    req = urllib.request.Request(base + path, data=None if body is None else json.dumps(body).encode(), headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=30) as response:
            return response.status, json.load(response)['data']
    except urllib.error.HTTPError as error:
        return error.code, None


def expect(code, result, label):
    assert result[0] == code, (label, result[0], code)
    print('PASS ' + label, flush=True)
    return result[1]


accounts, mid, project = [], None, None
try:
    frozen_before = sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    for _ in range(2):
        account = {'username':'reading_qa_' + uuid.uuid4().hex[:12], 'password':secrets.token_urlsafe(24), 'nickname':'Reading QA fixture'}
        expect(200,request('/user/register',body=account,method='POST'),'register isolated account')
        accounts.append(expect(200,request('/user/login',body=account,method='POST'),'login isolated account'))
    owner, other = [account['token'] for account in accounts]
    user = int(accounts[0]['userInfo']['id'])
    mid = int(sql(f"INSERT INTO media_files(user_id,filename,status,file_path,content_hash) VALUES({user},'reading-question-fixture.mp4','COMPLETED','fixture-qa-source','fixture-qa-hash'); SELECT LAST_INSERT_ID();"))
    quote = 'The survey collected 40 responses from an online questionnaire. This descriptive sample does not establish causation.'
    context = {'source':'fixture-qa-source','userGoal':'','segments':[
        {'startMs':60000,'endMs':120000,'transcript':quote,'ocrTexts':['SURVEY RESULTS'],'evidenceFrames':[]},
        {'startMs':120000,'endMs':180000,'transcript':'A separate segment describes a spacecraft.','ocrTexts':[],'evidenceFrames':[]}]}
    sql(f"INSERT INTO agent_checkpoints(media_id,checkpoint_key,stage,payload) VALUES({mid},'media:context','CONTEXT_COMPLETED',{literal(json.dumps(context))});")
    version = expect(200,request(f'/media/{mid}/reading',owner),'read current source version')['sourceVersion']
    endpoint = f'/media/{mid}/reading/questions'
    query = endpoint + '?version=' + version
    body = {'sourceVersion':version,'chapterId':'segment-0','source':'ASR','quote':quote,
        'question':'这项调查收集了多少份回答，能否据此证明因果关系？','requestId':str(uuid.uuid4()),'retry':False,'attempt':0}
    expect(401,request(query),'anonymous history rejected')
    expect(403,request(query,other),'cross-account history rejected')
    expect(404,request(endpoint,other,body,'POST'),'cross-account question rejected before enqueue')
    expect(409,request(endpoint,owner,{**body,'sourceVersion':'b'*64},'POST'),'stale source submission rejected')
    expect(400,request(endpoint,owner,{**body,'quote':'An AI interpretation'},'POST'),'AI rewrite cannot masquerade as original')
    expect(400,request(endpoint,owner,{**body,'quote':context['segments'][1]['transcript']},'POST'),'another chapter cannot leak into this selection')
    expect(400,request(endpoint,owner,{**body,'source':'OCR'},'POST'),'ASR quote cannot be relabelled as OCR')
    expect(400,request(endpoint,owner,{**body,'question':'x'*501},'POST'),'question size bound enforced')
    assert expect(200,request(query,owner),'GET never submits or invokes a model') == []
    project = int(expect(200,request('/research/projects',owner,{'name':'Reading QA fixture','question':'Survey findings'},'POST'),'create isolated evidence workspace')['id'])
    expect(200,request(f'/research/projects/{project}/media',owner,{'mediaId':mid},'POST'),'link fixture source')
    if live:
        job = expect(202,request(endpoint,owner,body,'POST'),'one live scoped question accepted')
        deadline = time.monotonic() + 100
        while time.monotonic() < deadline:
            history = expect(200,request(query,owner),'read live question status')
            job = history[0]
            if job['status'] in ('COMPLETED','FAILED'):
                break
            time.sleep(3)
        assert job['status'] == 'COMPLETED', ('Live question did not complete', job['status'], job.get('error'))
        answer = job['answer']
        assert not answer['insufficient'] and ('40' in answer['answer'] or '四十' in answer['answer'])
        assert answer['citations'] and all(c['quote'] in quote for c in answer['citations'])
        assert job['selection']['startMs'] == 60000 and job['selection']['endMs'] == 120000
        print('PASS real Turing answer uses the selected source and server-owned time range', flush=True)
    else:
        # 同时发送相同请求后，既核对两个响应里的任务 ID，也查数据库条数，才能验证重复提交只创建了一条记录。
        with ThreadPoolExecutor(max_workers=2) as executor:
            queued = [expect(202,result,'concurrent requests reuse one queued question') for result in executor.map(lambda _:request(endpoint,owner,body,'POST'),range(2))]
        assert queued[0]['id'] == queued[1]['id'] and sql(f'SELECT COUNT(*) FROM reading_questions WHERE media_id={mid}') == '1'
        job = queued[0]
        expect(409,request(endpoint,owner,{**body,'question':'Changed question'},'POST'),'same request ID cannot change frozen input')
        expect(409,request(endpoint,owner,{**body,'requestId':str(uuid.uuid4())},'POST'),'one active question per video')
        assert expect(200,request(query,owner),'refresh restores accepted question')[0]['selection']['quote'] == quote
        sql(f"UPDATE reading_questions SET status='FAILED',error_message='Fixture failure' WHERE id={job['id']};")
        expect(409,request(endpoint,owner,{**body,'retry':True,'attempt':0},'POST'),'stale retry rejected')
        expect(202,request(endpoint,owner,{**body,'retry':True,'attempt':1},'POST'),'explicit retry increments persisted attempt')
        sql(f"UPDATE reading_questions SET status='FAILED',attempt_count=3 WHERE id={job['id']};")
        expect(409,request(endpoint,owner,{**body,'retry':True,'attempt':3},'POST'),'retry limit enforced')
        answer = {'answer':'40 responses; no causal conclusion.','insufficient':False,'citations':[{'quote':'40 responses'}]}
        sql(f"UPDATE reading_questions SET status='COMPLETED',result_json={literal(json.dumps(answer))} WHERE id={job['id']};")
    evidence = expect(200,request(f'/research/projects/{project}/evidence',owner,{'mediaId':mid,'startMs':60000,'endMs':120000,'source':'ASR','quote':answer['citations'][0]['quote']},'POST'),'answer citation becomes pending evidence')
    assert not evidence['confirmed']
    cached = expect(200,request(endpoint,owner,body,'POST'),'completed question reused without another model request')
    assert cached['id'] == job['id']
    assert expect(200,request(query,owner),'saved answer survives fresh history read')[0]['answer']['citations']
    context['segments'][0]['transcript'] += ' Source version changed.'
    sql(f"UPDATE agent_checkpoints SET payload={literal(json.dumps(context))} WHERE media_id={mid} AND checkpoint_key='media:context';")
    clear_fixture_context(mid)
    expect(409,request(query,owner),'old history cannot appear under new parsing')
    new_version = expect(200,request(f'/media/{mid}/reading',owner),'read changed parsing version')['sourceVersion']
    assert expect(200,request(endpoint+'?version='+new_version,owner),'new parsing has separate question history') == []
    assert frozen_before == sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    print('PASS existing frozen reports unchanged',flush=True)
finally:
    if project:
        sql(f'DELETE FROM research_evidence WHERE project_id={project}; DELETE FROM research_project_media WHERE project_id={project}; DELETE FROM research_projects WHERE id={project};')
    if mid:
        clear_fixture_context(mid)
        sql(f'DELETE FROM agent_checkpoints WHERE media_id={mid}; DELETE FROM media_files WHERE id={mid};')
    for account in accounts:
        request('/user/logout',account['token'],method='POST')
        sql(f"DELETE FROM users WHERE id={int(account['userInfo']['id'])};")
    print('Only this run fixture records cleaned',flush=True)
