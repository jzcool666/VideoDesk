# 临时验收环境里的模型替身。返回可重复的协议响应，让测试能对问答与报告的结果作确定断言。
"""Loopback-only deterministic model protocols for isolated acceptance, never a real provider."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import threading
import time
import uuid
import urllib.request

QUOTE = '每条研究结论都应保留来源，并由人核验。'


class FixtureModels:
    def __init__(self):
        self.calls = 0
        self.transcript = QUOTE
        fixture = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def read_body(self):
                if self.headers.get('Transfer-Encoding', '').lower() != 'chunked':
                    return self.rfile.read(int(self.headers.get('Content-Length', 0)))
                body = bytearray()
                while True:
                    size = int(self.rfile.readline().split(b';', 1)[0].strip(), 16)
                    if size == 0:
                        while self.rfile.readline() not in (b'\r\n', b''):
                            pass
                        return bytes(body)
                    body.extend(self.rfile.read(size))
                    if self.rfile.read(2) != b'\r\n':
                        raise ValueError('Incomplete chunk in local model request')

            def do_POST(self):
                fixture.calls += 1
                raw = self.read_body()
                if self.path == '/asr':
                    result = {'text': fixture.transcript, 'segments': [{'start': 0.25, 'end': 3.5, 'text': fixture.transcript}]}
                elif self.path.endswith('/embeddings'):
                    result = {'data': [{'embedding': [1.0, 0.0]}]}
                elif self.path.endswith('/chat/completions'):
                    request = json.loads(raw)
                    try:
                        content = json.loads(request['messages'][-1]['content'])
                    except (ValueError, TypeError):
                        content = {}
                    prompt = request['messages'][-1]['content']
                    if isinstance(prompt,str) and '你是 Video Agent 的 Planner' in prompt:
                        answer = {'understoodGoal':'核对来源','tasks':['核对原文']}
                    elif isinstance(prompt,str) and '你是 Video Agent 的 Executor' in prompt:
                        answer = {'title':'来源核验','conclusions':[QUOTE],
                                  'evidence':[{'timestampMs':500,'source':'ASR','content':QUOTE,'claim':QUOTE}],
                                  'suggestions':['回看片段'],'sections':[]}
                    elif isinstance(prompt,str) and '你是 Video Agent 的 Critic' in prompt:
                        answer = {'passed':True,'feedback':[],'missingRequirements':[],
                                  'unsupportedClaims':[],'requiredTimestamps':[]}
                    elif 'selection' in content:
                        answer = {'answer': '这段资料要求保留来源并人工核验。', 'insufficient': False,
                                  'citations': [{'quote': content['selection']['quote']}]}
                    elif 'evidence' in content:
                        answer = {'title': '自制资料的来源核验', 'sections': [{'heading': '保留来源', 'claims': [
                            {'text': '每条研究结论都应保留来源并人工核验。',
                             'evidenceIds': [content['evidence'][0]['card']['id']]}]}],
                            'limitations': ['协议夹具仅验证流程，不代表模型能力。']}
                    else:
                        answer = {'semanticQuery': '来源', 'keywords': ['来源', '研究', '核验'], 'visualKeywords': []}
                    result = {'model': 'isolated-protocol-fixture', 'choices': [{'index': 0,
                        'message': {'role': 'assistant', 'content': json.dumps(answer, ensure_ascii=False)},
                        'finish_reason': 'stop'}], 'usage': {'prompt_tokens': 0, 'completion_tokens': 0}}
                else:
                    self.send_error(404)
                    return
                body = json.dumps(result, ensure_ascii=False).encode()
                self.send_response(200)
                self.send_header('Connection', 'close')
                self.send_header('Content-Type', 'application/json')
                self.send_header('Content-Length', str(len(body)))
                self.end_headers()
                self.wfile.write(body)

        self.server = ThreadingHTTPServer(('127.0.0.1', 0), Handler)
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()
        self.base = 'http://127.0.0.1:' + str(self.server.server_port)

    def close(self):
        self.server.shutdown()
        self.server.server_close()


def wait_for(read, completed, label):
    deadline = time.monotonic() + 90
    while time.monotonic() < deadline:
        result = read()
        if completed(result):
            return result
        if isinstance(result, dict) and result.get('status', result.get('state')) == 'FAILED':
            raise AssertionError(label + ' failed')
        time.sleep(0.3)
    raise AssertionError(label + ' timed out')


# 测试流程用模型替身返回固定材料，再等任务从排队进入终态。这样可以单独检查持久化、轮询和来源关联。
def reading_flow(api, base, token, media, after_queued=lambda: None):
    api(base, f'/analysis/transcribe?id={media}', token, method='POST', expected=202)
    after_queued()
    wait_for(lambda: api(base, f'/analysis/transcription-status?id={media}', token),
             lambda r: r['state'] == 'COMPLETED', 'transcription')
    reading = api(base, f'/media/{media}/reading', token)
    chapter = reading['chapters'][0]
    assert chapter['transcript'] == QUOTE and chapter['cues'][0]['startMs'] == 250
    question = api(base, f'/media/{media}/reading/questions', token, {
        'sourceVersion': reading['sourceVersion'], 'chapterId': chapter['id'], 'source': 'ASR',
        'quote': QUOTE, 'question': '为什么需要保留来源？', 'requestId': str(uuid.uuid4()),
        'retry': False, 'attempt': 0}, 'POST', expected=202)
    history = lambda: api(base, f'/media/{media}/reading/questions?version={reading["sourceVersion"]}', token)
    rows = wait_for(history, lambda r: any(q['id'] == question['id'] and q['status'] == 'COMPLETED' for q in r), 'source question')
    assert next(q for q in rows if q['id'] == question['id'])['answer']['citations'][0]['quote'] == QUOTE


def research_flow(api, base, token, media, project, card):
    result = api(base, f'/research/projects/{project}/search', token, {'query': '来源', 'mediaIds': [media]}, 'POST')
    assert result['hits'] and result['sources'][0]['status'] == 'SEARCHED'
    card = api(base, f'/research/projects/{project}/evidence/{card["id"]}/edit', token,
               {'version': card['version'], 'note': '协议验收确认', 'tag': '自制示例', 'confirmed': True}, 'POST')
    report = api(base, f'/research/projects/{project}/reports', token,
                 {'requestKey': str(uuid.uuid4()), 'evidence': [{'id': card['id'], 'version': card['version']}]}, 'POST', expected=202)
    path = f'/research/projects/{project}/reports/{report["id"]}'
    detail = wait_for(lambda: api(base, path, token), lambda r: r['task']['status'] == 'COMPLETED', 'report')
    draft = detail['result']
    draft['title'] = '自制资料的人工修订'
    revision = api(base, path + '/revisions', token, {'baseRevision': 0, 'content': draft, 'note': '协议验收修订'}, 'POST')
    confirmed = api(base, path + '/confirm', token, {'baseRevision': revision['number'], 'checked': True, 'note': '协议验收核对'}, 'POST')
    for format in ('markdown', 'html'):
        request = urllib.request.Request(base + path + f'/revisions/{confirmed["number"]}/{format}',
                                         headers={'Authorization': 'Bearer ' + token})
        with urllib.request.urlopen(request, timeout=15) as response:
            assert '自制资料的人工修订' in response.read().decode()
    return path, confirmed['number']
