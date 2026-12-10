# 为图文阅读接口构造测试资料，核对所属用户、章节、来源版本与读取结果。
"""Local isolated reader API/DB contract checks. No model calls, no user-data edits."""
from local_runtime import local_container

import ipaddress
import json
from pathlib import Path
import secrets
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid

if sys.argv[1:] != ['--local-fixtures']:
    raise SystemExit('Usage in WSL: python3 scripts/check-video-reading.py --local-fixtures')
settings = {}
for line in (Path(__file__).resolve().parents[1] / '.env').read_text(encoding='utf-8-sig').splitlines():
    key, sep, value = line.partition('=')
    if sep and key in ('SERVER_ADDRESS', 'SERVER_PORT', 'MINIO_ENDPOINT', 'MINIO_BUCKET_NAME'):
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
            return response.status, json.load(response)['data'], response.headers.get('Cache-Control')
    except urllib.error.HTTPError as error:
        return error.code, None, None


def expect(code, result, label):
    assert result[0] == code, (label, result[0], code)
    print('PASS ' + label, flush=True)
    return result[1]


accounts, mids, project_ids = [], [], []
try:
    frozen_before = sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    for _ in range(2):
        body = {'username': 'reader_' + uuid.uuid4().hex[:12], 'password': secrets.token_urlsafe(24), 'nickname': 'Reader fixture'}
        expect(200, request('/user/register', body=body, method='POST'), 'register fixture')
        accounts.append(expect(200, request('/user/login', body=body, method='POST'), 'login fixture'))
    owner, other = [a['token'] for a in accounts]
    user = int(accounts[0]['userInfo']['id'])
    for filename in ['reading.mp4', 'unparsed.mp4']:
        mids.append(int(sql(f"INSERT INTO media_files(user_id,filename,status,file_path,content_hash) VALUES({user},'{filename}','COMPLETED','fixture-reader-source','fixture-reader-hash'); SELECT LAST_INSERT_ID();")))
    mid = mids[0]
    context = {'source':'fixture-reader-source','userGoal':'','segments':[
        {'startMs':60000,'endMs':120000,'transcript':'This is the literal original.', 'ocrTexts':['SCREEN ORIGINAL'],
         'evidenceFrames':['/tmp/local.jpg','https://example.test/remote.jpg','fixture-reader-source#timestampMs=60000']}]}
    analysis = {'goal':'Fixture analysis','plan':None,'round':1,'critique':None,'result':{
        'title':'Saved AI title','conclusions':['AI conclusion'],'suggestions':[],'sections':[],
        'evidence':[{'timestampMs':60000,'source':'ASR','content':'Model rewrite','claim':'AI interpretation'}]}}
    sql(f"INSERT INTO agent_checkpoints(media_id,checkpoint_key,stage,payload) VALUES({mid},'media:context','CONTEXT_COMPLETED',{literal(json.dumps(context))}),({mid},'goal:fixture:result','ANALYSIS_COMPLETED_WITH_WARNINGS',{literal(json.dumps(analysis))});")
    endpoint = f'/media/{mid}/reading'
    expect(401, request(endpoint), 'anonymous reading rejected')
    expect(403, request(endpoint, other), 'other account reading rejected')
    expect(404, request('/media/9223372036854775807/reading',owner), 'missing media rejected')
    view = expect(200, request(endpoint,owner),'saved context and AI result projected')
    assert request(endpoint,owner)[2] == 'no-store'
    assert view['analysis']['title'] == 'Saved AI title'
    assert view['chapters'][0]['transcript'] == 'This is the literal original.'
    assert view['chapters'][0]['commentary'][0]['claim'] == 'AI interpretation'
    assert view['chapters'][0]['frames'] == []
    assert 'fixture-reader-source' not in json.dumps(view)
    assert view['sourceVersion'] == expect(200, request(endpoint,owner),'refresh reuses same source identity')['sourceVersion']
    empty = expect(200, request(f'/media/{mids[1]}/reading',owner),'unparsed media has explicit empty reading')
    assert empty['chapters'] == [] and empty['analysis'] is None
    path = endpoint + '/frames/segment-0/0?version=' + view['sourceVersion']
    expect(401, request(path),'anonymous frame rejected')
    expect(403, request(path,other),'other account frame rejected')
    expect(404, request(path,owner),'unsafe non-storage references never published')
    expect(409, request(endpoint+'/frames/segment-0/0?version=old',owner),'stale source version rejected')
    before = sql(f'SELECT checkpoint_key,updated_at,SHA2(payload,256) FROM agent_checkpoints WHERE media_id={mid} ORDER BY checkpoint_key;')
    request(endpoint,owner)
    assert before == sql(f'SELECT checkpoint_key,updated_at,SHA2(payload,256) FROM agent_checkpoints WHERE media_id={mid} ORDER BY checkpoint_key;')
    print('PASS reading GET leaves checkpoints unchanged and makes no model request',flush=True)
    for name in ['linked','unlinked']:
        project_ids.append(expect(200,request('/research/projects',owner,{'name':name,'question':'Reader fixture only'},'POST'),'create fixture project')['id'])
    project = project_ids[0]
    expect(200,request(f'/research/projects/{project}/media',owner,{'mediaId':mid},'POST'),'link fixture source')
    filtered = expect(200,request(f'/research/projects?mediaId={mid}',owner),'only linked owned projects selectable')
    assert [p['id'] for p in filtered] == [project]
    expect(403,request(f'/research/projects?mediaId={mid}',other),'linked-project filter protects media ownership')
    adoption = {'mediaId':mid,'startMs':60000,'endMs':120000,'source':'ASR','quote':'literal original'}
    card = expect(200,request(f'/research/projects/{project}/evidence',owner,adoption,'POST'),'reader original becomes pending evidence')
    assert card['confirmed'] is False and card['quote'] == 'literal original'
    again = expect(200,request(f'/research/projects/{project}/evidence',owner,adoption,'POST'),'retry is idempotent')
    assert again['id'] == card['id']
    adoption['quote'] = 'AI interpretation'
    expect(400,request(f'/research/projects/{project}/evidence',owner,adoption,'POST'),'AI rewrite cannot masquerade as parsed original')
    assert frozen_before == sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    print('PASS existing frozen reports unchanged',flush=True)
finally:
    for pid in project_ids:
        sql(f'DELETE FROM research_evidence WHERE project_id={int(pid)}; DELETE FROM research_project_media WHERE project_id={int(pid)}; DELETE FROM research_projects WHERE id={int(pid)};')
    for mid in mids:
        sql(f'DELETE FROM agent_checkpoints WHERE media_id={int(mid)}; DELETE FROM media_files WHERE id={int(mid)};')
    for account in accounts:
        request('/user/logout',account['token'],method='POST')
        sql(f"DELETE FROM users WHERE id={int(account['userInfo']['id'])};")
    print('Only this run fixture records cleaned; user media and reports preserved',flush=True)
