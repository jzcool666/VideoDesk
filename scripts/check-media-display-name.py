# 对测试视频修改显示名，再通过 HTTP 和 SQL 核对名称持久化、原文件标识和用户归属。
"""Local isolated display-name persistence and ownership checks; no model calls."""
from local_runtime import local_container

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
    raise SystemExit('Usage in WSL: python3 scripts/check-media-display-name.py --local-fixtures')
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

def request(path, token=None, body=None, method='POST'):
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

accounts = []
mid = project = None
try:
    frozen_before = sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    for _ in range(2):
        body = {'username': 'name_' + uuid.uuid4().hex[:12], 'password': secrets.token_urlsafe(24), 'nickname': 'Display name fixture'}
        expect(200, request('/user/register', body=body), 'register fixture')
        accounts.append(expect(200, request('/user/login', body=body), 'login fixture'))
    owner, other = [account['token'] for account in accounts]
    user = int(accounts[0]['userInfo']['id'])
    mid = int(sql(f"INSERT INTO media_files(user_id,filename,status,file_path,content_hash) VALUES({user},'name-source.mp4','COMPLETED','fixture-source-object','fixture-hash'); SELECT LAST_INSERT_ID();"))
    endpoint = f'/media/{mid}/display-name'
    expect(200, request('/media/list', owner, method='GET'), 'prime old list cache')
    expect(401, request(endpoint, body={'displayName': 'blocked'}, method='PATCH'), 'anonymous rejected')
    expect(403, request(endpoint, other, {'displayName': 'blocked'}, 'PATCH'), 'other account rejected')
    expect(404, request('/media/9223372036854775807/display-name', owner, {'displayName': 'missing'}, 'PATCH'), 'missing media rejected')
    for value in [None, 'x' * 121, 'two\nlines']:
        expect(400, request(endpoint, owner, {'displayName': value}, 'PATCH'), 'invalid name rejected')
    result = expect(200, request(endpoint, owner, {'displayName': '  自定义视频备注  '}, 'PATCH'), 'save display name')
    assert result['filename'] == 'name-source.mp4' and result['displayName'] == '自定义视频备注'
    media = expect(200, request('/media/list', owner, method='GET'), 'fresh list cache')[0]
    assert media['displayName'] == '自定义视频备注'
    assert sql(f'SELECT filename,file_path,content_hash FROM media_files WHERE id={mid}') == 'name-source.mp4\tfixture-source-object\tfixture-hash'
    project = expect(200, request('/research/projects', owner, {'name': 'Display fixture', 'question': 'Fixture only'}), 'create fixture project')['id']
    expect(200, request(f'/research/projects/{project}/media', owner, {'mediaId': mid}), 'link source')
    linked = expect(200, request(f'/research/projects/{project}/media', owner, method='GET'), 'project source display name')
    assert linked[0]['displayName'] == '自定义视频备注' and linked[0]['filename'] == 'name-source.mp4'
    expect(200, request(endpoint, owner, {'displayName': ''}, 'PATCH'), 'restore original name')
    assert not expect(200, request('/media/list', owner, method='GET'), 'restored list')[0].get('displayName')
    assert frozen_before == sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    print('PASS original object identity and existing frozen reports unchanged', flush=True)
finally:
    if project:
        sql(f'DELETE FROM research_project_media WHERE project_id={int(project)}; DELETE FROM research_projects WHERE id={int(project)};')
    if mid:
        sql(f'DELETE FROM media_files WHERE id={int(mid)};')
    for account in accounts:
        request('/user/logout', account['token'])
        sql(f"DELETE FROM users WHERE id={int(account['userInfo']['id'])};")
    print('Fixture records cleaned; no user media or reports removed', flush=True)
