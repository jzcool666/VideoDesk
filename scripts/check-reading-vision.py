# 准备带证据帧的阅读页测试数据，再核验界面提交的画面问答。
# prepare、verify 和 cleanup 对应不同阶段。
"""Local disposable browser fixture. Prepare makes no model call; submit via UI.

Run under the project's WSL runtime: --prepare-ui, --verify-ui, --cleanup.
Only generated media/frames and this fixture's records are created or removed.
"""
from local_runtime import local_container

import datetime
import hashlib
import hmac
import ipaddress
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parents[1]
STATE = ROOT / '.local/vision-ui-fixture.json'
sys.path.insert(0, str(ROOT / 'scripts'))
from local_runtime import load_environment


def sql(query):
    return subprocess.run(['docker', 'exec', '-i', local_container('mysql'), 'sh', '-c',
        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --batch --skip-column-names "${MYSQL_DATABASE:-videodesk}"'],
        input=query, text=True, capture_output=True, check=True).stdout.strip()


def literal(value):
    return 'CONVERT(0x' + value.encode().hex() + ' USING utf8mb4)'


def api(path, token=None, body=None, method='GET'):
    host = os.environ.get('SERVER_ADDRESS', '127.0.0.1')
    if not ipaddress.ip_address(host).is_private:
        raise ValueError('Local backend only')
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    request = urllib.request.Request(f'http://{host}:{os.environ.get("SERVER_PORT", "9090")}' + path,
        data=None if body is None else json.dumps(body).encode(), headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.status, json.load(response)['data']
    except urllib.error.HTTPError as error:
        return error.code, None


def ok(result, code=200):
    assert result[0] == code, ('Unexpected local API status', result[0], code)
    return result[1]


def object_request(method, key, data=b'', mime='application/octet-stream'):
    """Sign only the fixture's local S3 objects; never print credentials/headers."""
    assert re.fullmatch(r'(evidence-frames/)?vision-ui-[a-f0-9]{32}\.(png|mp4)', key)
    endpoint = os.environ['MINIO_ENDPOINT'].rstrip('/')
    parsed = urllib.parse.urlparse(endpoint)
    if parsed.hostname not in ('localhost', '127.0.0.1') and not ipaddress.ip_address(parsed.hostname).is_private:
        raise ValueError('Local storage only')
    path = '/' + os.environ.get('MINIO_BUCKET', 'media') + '/' + key
    now = datetime.datetime.now(datetime.timezone.utc)
    stamp, day = now.strftime('%Y%m%dT%H%M%SZ'), now.strftime('%Y%m%d')
    digest = hashlib.sha256(data).hexdigest()
    canonical_headers = f'host:{parsed.netloc}\nx-amz-content-sha256:{digest}\nx-amz-date:{stamp}\n'
    signed = 'host;x-amz-content-sha256;x-amz-date'
    canonical = '\n'.join([method, path, '', canonical_headers, signed, digest])
    scope = day + '/us-east-1/s3/aws4_request'
    string = 'AWS4-HMAC-SHA256\n' + stamp + '\n' + scope + '\n' + hashlib.sha256(canonical.encode()).hexdigest()
    key_bytes = ('AWS4' + os.environ['MINIO_SECRET_KEY']).encode()
    for part in (day, 'us-east-1', 's3', 'aws4_request'):
        key_bytes = hmac.new(key_bytes, part.encode(), hashlib.sha256).digest()
    signature = hmac.new(key_bytes, string.encode(), hashlib.sha256).hexdigest()
    auth = f'AWS4-HMAC-SHA256 Credential={os.environ["MINIO_ACCESS_KEY"]}/{scope}, SignedHeaders={signed}, Signature={signature}'
    req = urllib.request.Request(endpoint + path, data=data if method == 'PUT' else None, method=method,
        headers={'Authorization': auth, 'x-amz-date': stamp, 'x-amz-content-sha256': digest, 'Content-Type': mime})
    with urllib.request.urlopen(req, timeout=30) as response:
        assert response.status in (200, 204)
    return endpoint + path


def save(state):
    STATE.parent.mkdir(exist_ok=True)
    STATE.write_text(json.dumps(state, ensure_ascii=False), encoding='utf-8')


def prepare():
    if STATE.exists():
        raise SystemExit('Clean the prior isolated fixture first')
    tag = uuid.uuid4().hex
    state = {'username': 'vision_ui_' + tag[:12], 'password': secrets.token_urlsafe(24),
        'accounts': [], 'objects': [], 'media': None, 'project': None,
        'reports': sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')}
    save(state)
    for name in (state['username'], 'vision_other_' + tag[:12]):
        account = {'username': name, 'password': state['password'], 'nickname': '界面验收测试'}
        ok(api('/user/register', body=account, method='POST'))
        state['accounts'].append(ok(api('/user/login', body=account, method='POST')))
        save(state)
    token = state['accounts'][0]['token']
    user = int(state['accounts'][0]['userInfo']['id'])
    directory = ROOT / '.local' / ('vision-ui-' + tag)
    directory.mkdir()
    state['directory'] = str(directory)
    code = ''.join(str(secrets.randbelow(10)) for _ in range(4))
    state['code'] = code
    ffmpeg = str(ROOT / '.local/tools/ffmpeg-master-latest-linux64-gpl/bin/ffmpeg')
    video, frame = directory / 'sample.mp4', directory / 'sample.png'
    filters = f'drawbox=x=50:y=120:w=100:h=100:color=red:t=fill,drawbox=x=490:y=120:w=100:h=100:color=blue:t=fill,drawtext=fontfile=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf:text={code}:fontcolor=black:fontsize=60:x=(w-tw)/2:y=(h-th)/2'
    subprocess.run([ffmpeg, '-hide_banner', '-loglevel', 'error', '-y', '-f', 'lavfi', '-i', 'color=white:s=640x360:r=10:d=2',
        '-vf', filters, '-c:v', 'libx264', '-pix_fmt', 'yuv420p', str(video)], check=True)
    extraction = subprocess.run([ffmpeg, '-hide_banner', '-y', '-i', str(video), '-vf', 'select=eq(n\\,14),showinfo',
        '-fps_mode', 'vfr', '-frames:v', '1', str(frame)], text=True, capture_output=True, check=True)
    actual = re.search(r'pts_time:([0-9.]+)', extraction.stderr)
    assert actual and round(float(actual[1]) * 1000) == 1400
    urls = []
    for key, file, mime in [('vision-ui-' + tag + '.mp4', video, 'video/mp4'),
                            ('evidence-frames/vision-ui-' + tag + '.png', frame, 'image/png')]:
        state['objects'].append(key)
        save(state)
        urls.append(object_request('PUT', key, file.read_bytes(), mime))
    mid = int(sql(f"INSERT INTO media_files(user_id,filename,display_name,status,file_path,content_hash) VALUES({user},'vision-ui-sample.mp4',{literal('画面与选段问答验收')},'COMPLETED',{literal(urls[0])},{literal(tag)}); SELECT LAST_INSERT_ID();"))
    state['media'] = mid
    save(state)
    transcript = 'The survey collected 40 responses from an online questionnaire. This descriptive sample does not establish causation.'
    context = {'source': urls[0], 'userGoal': '', 'segments': [
        {'startMs': 0, 'endMs': 1000, 'transcript': transcript, 'ocrTexts': [], 'evidenceFrames': []},
        {'startMs': 1000, 'endMs': 2000, 'transcript': 'Trap text: 0000 and green squares.', 'ocrTexts': ['UNRELATED TRAP 0000'],
         'evidenceFrames': [urls[1]], 'frameRefs': [{'source': urls[1], 'timestampMs': 1400}]}]}
    sql(f"INSERT INTO agent_checkpoints(media_id,checkpoint_key,stage,payload) VALUES({mid},'media:context','CONTEXT_COMPLETED',{literal(json.dumps(context))});")
    document = ok(api(f'/media/{mid}/reading', token))
    state['version'] = document['sourceVersion']
    assert document['chapters'][1]['frames'][0]['timestampMs'] == 1400
    topics = [{'id': 'survey', 'title': '调查方法与结论边界', 'startMs': 0, 'endMs': 1000, 'segmentIds': ['segment-0'],
        'children': [{'id': 'sample', 'title': '样本数量：40份问卷', 'startMs': 0, 'endMs': 1000, 'segmentIds': ['segment-0'], 'children': []}]},
        {'id': 'visual', 'title': '画面观察', 'startMs': 1000, 'endMs': 2000, 'segmentIds': ['segment-1'],
        'children': [{'id': 'shapes', 'title': '数字与左右色块', 'startMs': 1000, 'endMs': 2000, 'segmentIds': ['segment-1'], 'children': []}]}]
    sql(f"INSERT INTO reading_topic_outlines(media_id,source_version,status,snapshot_json,result_json) VALUES({mid},{literal(state['version'])},'COMPLETED','{{}}',{literal(json.dumps(topics))});")
    project = ok(api('/research/projects', token, {'name': '问答界面验收工作区', 'question': '调查与画面解读'}, 'POST'))
    state['project'] = int(project['id'])
    ok(api(f'/research/projects/{state["project"]}/media', token, {'mediaId': mid}, 'POST'))
    save(state)
    print(json.dumps({'username': state['username'], 'media': mid, 'project': state['project'], 'timestampMs': 1400}))


# 界面已经提交画面问题后，再核对服务端保存的任务和图片来源。准备夹具和验证结果分开，方便中间进行浏览器操作。
def verify():
    state = json.loads(STATE.read_text())
    token, other = [a['token'] for a in state['accounts']]
    mid, version = state['media'], state['version']
    endpoint = f'/media/{mid}/reading/questions'
    history = ok(api(endpoint + '?version=' + version, token))
    text = next(r for r in history if r['selection']['source'] == 'ASR')
    visual = next(r for r in history if r['selection']['source'] == 'FRAME')
    assert text['status'] == visual['status'] == 'COMPLETED'
    assert '40' in text['answer']['answer'] and text['answer']['citations']
    answer = visual['answer']
    assert not answer['insufficient'] and state['code'] in answer['answer']
    assert ('红' in answer['answer'] or 'red' in answer['answer'].lower()) and ('蓝' in answer['answer'] or 'blue' in answer['answer'].lower())
    assert answer['citations'] == [] and visual['selection']['frame']['timestampMs'] == 1400
    image = f'{endpoint}/{visual["id"]}/frame?version={version}'
    assert ok(api(image, token)).startswith('data:image/png;base64,')
    ok(api(image, other), 403)
    ok(api(image), 401)
    for row in (text, visual):
        body = {k: row['selection'][k] for k in ('sourceVersion', 'chapterId', 'source', 'quote', 'question')}
        body.update(requestId=row['requestId'], retry=False, attempt=0)
        if row is visual:
            body['frameIndex'] = 0
        assert ok(api(endpoint, token, body, 'POST'))['id'] == row['id']
    frame_request = {**body, 'requestId': str(uuid.uuid4()), 'frameIndex': 99}
    ok(api(endpoint, token, frame_request, 'POST'), 400)
    ok(api(endpoint, token, {**frame_request, 'frameIndex': 0, 'quote': 'injected'}, 'POST'), 400)
    ok(api(endpoint, token, {**frame_request, 'frameIndex': 0, 'sourceVersion': 'b' * 64}, 'POST'), 409)
    key = next(k for k in state['objects'] if k.endswith('.png'))
    object_request('PUT', key, b'replaced image', 'image/png')
    try:
        ok(api(image, token), 422)
    finally:
        object_request('PUT', key, (Path(state['directory']) / 'sample.png').read_bytes(), 'image/png')
    assert state['reports'] == sql('SELECT id,SHA2(snapshot_json,256) FROM research_reports ORDER BY id;')
    usage = sql(f'SELECT source_version,model_name,input_tokens,output_tokens,attempt_count FROM reading_questions WHERE media_id={mid} ORDER BY id;')
    (ROOT / '.local/vision-ui-verification.json').write_text(json.dumps({'questions': history, 'usage': usage,
        'checks': 'real text and visual answers, actual PTS, byte identity, owner/version/index/quote guards, idempotent replay, unchanged reports'}, ensure_ascii=False, indent=2))
    print('PASS real Turing text and native image answers; actual 1400ms PTS; history digest/ownership; replay and invalid-input guards; existing reports unchanged')


def cleanup():
    state = json.loads(STATE.read_text())
    if state['project']:
        pid = int(state['project'])
        sql(f'DELETE FROM research_evidence WHERE project_id={pid}; DELETE FROM research_project_media WHERE project_id={pid}; DELETE FROM research_projects WHERE id={pid};')
    if state['media']:
        mid = int(state['media'])
        subprocess.run(['docker', 'exec', local_container('redis'), 'sh', '-c',
            'REDISCLI_AUTH="$REDIS_PASSWORD" exec redis-cli "$@"', 'redis-cli', 'DEL', f'videodesk:agent:checkpoint:{mid}'], capture_output=True, check=True)
        sql(f'DELETE FROM agent_checkpoints WHERE media_id={mid}; DELETE FROM media_files WHERE id={mid};')
    for account in state['accounts']:
        api('/user/logout', account['token'], method='POST')
        sql(f'DELETE FROM users WHERE id={int(account["userInfo"]["id"])};')
    for key in state['objects']:
        object_request('DELETE', key)
    STATE.unlink()
    print('Cleaned only this generated fixture and its objects')


if __name__ == '__main__':
    load_environment()
    action = {'--prepare-ui': prepare, '--verify-ui': verify, '--cleanup': cleanup}.get(' '.join(sys.argv[1:]))
    if not action:
        raise SystemExit('Use --prepare-ui | --verify-ui | --cleanup')
    action()
