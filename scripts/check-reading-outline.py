# 准备隔离的阅读资料并提交或查询主题目录，核查来源版本、任务复用和并发行为。
"""Isolated local outline contracts; requires a paused outline worker, never calls a paid model."""
from local_runtime import local_container

from concurrent.futures import ThreadPoolExecutor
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
    raise SystemExit('Use --local-fixtures with reading.outline.worker-enabled=false')
processes = subprocess.check_output(['ps', '-eo', 'args'], text=True)
if not any(line.startswith('java ') and 'videodesk-server-0.0.1-SNAPSHOT.jar' in line and '--reading.outline.worker-enabled=false' in line for line in processes.splitlines()):
    raise SystemExit('Refusing to enqueue fixtures without an explicitly paused outline worker')
settings = {}
for line in (Path(__file__).resolve().parents[1] / '.env').read_text(encoding='utf-8-sig').splitlines():
    key, sep, value = line.partition('=')
    if sep and key in ('SERVER_ADDRESS', 'SERVER_PORT'):
        settings[key] = value.strip()
host = settings.get('SERVER_ADDRESS', '127.0.0.1')
if host not in subprocess.check_output(['hostname', '-I'], text=True).split() + ['127.0.0.1'] or not ipaddress.ip_address(host).is_private:
    raise SystemExit('Only local WSL backend allowed')
base = f"http://{host}:{settings.get('SERVER_PORT', '9090')}"


def sql(query):
    return subprocess.run(['docker', 'exec', '-i', local_container('mysql'), 'sh', '-c',
        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --batch --skip-column-names "${MYSQL_DATABASE:-videodesk}"'],
        input=query, text=True, capture_output=True, check=True).stdout.strip()


def literal(value):
    return 'CONVERT(0x' + value.encode().hex() + ' USING utf8mb4)'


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


accounts, mid = [], None
try:
    frozen_before = sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    for _ in range(2):
        body = {'username': 'outline_' + uuid.uuid4().hex[:12], 'password': secrets.token_urlsafe(24), 'nickname': 'Outline fixture'}
        expect(200, request('/user/register', body=body, method='POST'), 'register isolated fixture')
        accounts.append(expect(200, request('/user/login', body=body, method='POST'), 'login isolated fixture'))
    owner, other = [a['token'] for a in accounts]
    user = int(accounts[0]['userInfo']['id'])
    mid = int(sql(f"INSERT INTO media_files(user_id,filename,status,file_path,content_hash) VALUES({user},'outline-fixture.mp4','COMPLETED','fixture-reader-source','outline-hash'); SELECT LAST_INSERT_ID();"))
    context = {'source':'fixture-reader-source','userGoal':'','segments':[{'startMs':0,'endMs':60000,'transcript':'An original about research purpose and method.', 'ocrTexts':['PURPOSE'], 'evidenceFrames':[]}]}
    sql(f"INSERT INTO agent_checkpoints(media_id,checkpoint_key,stage,payload) VALUES({mid},'media:context','CONTEXT_COMPLETED',{literal(json.dumps(context))});")
    view = expect(200, request(f'/media/{mid}/reading', owner), 'read current source version')
    version = view['sourceVersion']
    endpoint = f'/media/{mid}/reading/outline'
    query = endpoint + '?version=' + version
    expect(401, request(query), 'anonymous outline rejected')
    expect(403, request(query, other), 'cross-account outline read rejected')
    expect(404, request(endpoint, other, {'sourceVersion':version}, 'POST'), 'cross-account generation rejected')
    expect(409, request(endpoint+'?version=old', owner), 'stale outline source rejected')
    empty = expect(200, request(query, owner), 'GET does not enqueue a generation')
    assert empty['status'] == 'NOT_STARTED' and sql(f'SELECT COUNT(*) FROM reading_topic_outlines WHERE media_id={mid}') == '0'
    body = {'sourceVersion':version,'retry':False,'attempt':0}
    with ThreadPoolExecutor(max_workers=2) as executor:
        responses = list(executor.map(lambda _: request(endpoint,owner,body,'POST'), range(2)))
    queued = [expect(202,r,'concurrent submit returns durable queued task') for r in responses]
    assert queued[0]['id'] == queued[1]['id'] and queued[0]['attempt'] == queued[1]['attempt'] == 1
    assert sql(f'SELECT COUNT(*) FROM reading_topic_outlines WHERE media_id={mid}') == '1'
    job = int(queued[0]['id'])
    assert expect(200,request(query,owner),'refresh recovers queued task')['id'] == job
    sql(f"UPDATE reading_topic_outlines SET status='FAILED',error_message='Fixture busy' WHERE id={job};")
    failed = expect(200,request(query,owner),'failure stays visible without automatic retry')
    assert failed['attempt'] == 1
    expect(409,request(endpoint,owner,{'sourceVersion':version,'retry':True,'attempt':0},'POST'),'stale retry attempt rejected')
    expect(202,request(endpoint,owner,{'sourceVersion':version,'retry':True,'attempt':1},'POST'),'explicit retry increments attempt')
    sql(f"UPDATE reading_topic_outlines SET status='FAILED',attempt_count=3,error_message='Fixture limit' WHERE id={job};")
    expect(409,request(endpoint,owner,{'sourceVersion':version,'retry':True,'attempt':3},'POST'),'finite retry limit enforced')
    nodes = [{'id':'topic-0','title':'研究目的与方法','startMs':0,'endMs':60000,'segmentIds':['segment-0'],'children':[]}]
    sql(f"UPDATE reading_topic_outlines SET status='COMPLETED',result_json={literal(json.dumps(nodes))} WHERE id={job};")
    saved = expect(200,request(query,owner),'persisted hierarchy returned without generation')
    assert saved['topics'][0]['title'] == '研究目的与方法'
    cached = expect(200,request(endpoint,owner,body,'POST'),'completed source is reused')
    assert cached['id'] == job and cached['attempt'] == 3
    assert frozen_before == sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    print('PASS existing frozen reports unchanged; fixture worker never called a model', flush=True)
finally:
    if mid:
        sql(f'DELETE FROM reading_topic_outlines WHERE media_id={mid}; DELETE FROM agent_checkpoints WHERE media_id={mid}; DELETE FROM media_files WHERE id={mid};')
    for account in accounts:
        request('/user/logout',account['token'],method='POST')
        sql(f"DELETE FROM users WHERE id={int(account['userInfo']['id'])};")
    print('Only isolated fixture records cleaned', flush=True)
