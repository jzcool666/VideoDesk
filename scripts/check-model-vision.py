# 生成一张内容可核对的测试图，对真实视觉模型发出请求。用已知图案判断模型是否实际收到了图片。
"""One live image-input check using only an artificial, randomly coded PNG.

Reads the existing .env as data. Does not send user videos, print credentials,
change configuration or integrate vision into the application's analysis flow.
"""
import base64
import json
from pathlib import Path
import secrets
import struct
import sys
import time
import urllib.error
import urllib.request
import zlib

if sys.argv[1:] != ['--live']:
    raise SystemExit('Usage: python scripts/check-model-vision.py --live (one model request)')
root = Path(__file__).resolve().parents[1]
settings = {}
for line in (root / '.env').read_text(encoding='utf-8-sig').splitlines():
    key, sep, value = line.partition('=')
    if sep and not key.lstrip().startswith('#'):
        settings[key.strip()] = value.strip().strip("\"'")

digits = ['11111100011000110001100011000111111', '00100011000010000100001000010001110',
          '11111000010000111111100001000011111', '11111000010000101111000010000111111',
          '10001100011000111111000010000100001', '11111100001000011111000010000111111',
          '11111100001000011111100011000111111', '11111000010001000100010000100001000',
          '11111100011000111111100011000111111', '11111100011000111111000010000111111']
code = ''.join(str(secrets.randbelow(10)) for _ in range(4))
w, h = 640, 480
pixels = bytearray([255] * (w*h*3))
def paint(x, y, color):
    index = (y*w+x)*3
    pixels[index:index+3] = bytes(color)
for y in range(h):
    for x in range(w):
        if (x-120)**2+(y-90)**2 <= 58**2:
            paint(x, y, (230, 35, 45))
        elif 25 <= y <= 145 and abs(x-515) <= (y-25)*65/120:
            paint(x, y, (35, 80, 230))
        elif 265 <= x <= 375 and 330 <= y <= 440:
            paint(x, y, (25, 165, 65))
for i, number in enumerate(code):
    for cell, bit in enumerate(digits[int(number)]):
        if bit == '1':
            for dy in range(8):
                for dx in range(8):
                    paint(224+i*48+(cell%5)*8+dx, 205+(cell//5)*8+dy, (20,20,20))
def chunk(kind, data):
    return struct.pack('!I', len(data))+kind+data+struct.pack('!I',zlib.crc32(kind+data)&0xffffffff)
raw = b''.join(b'\0'+pixels[y*w*3:(y+1)*w*3] for y in range(h))
png = b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('!2I5B',w,h,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(raw))+chunk(b'IEND',b'')
directory = root / '.local' / 'vision-probe'
directory.mkdir(parents=True, exist_ok=True)
(directory / 'fixture.png').write_bytes(png)
payload = {
    'model': settings['LLM_MODEL'], 'max_tokens': 512, 'thinking': {'type':'disabled'}, 'stream': True,
    'messages': [{'role':'user','content':[
        {'type':'text','text':'只根据这张图片回答。请输出JSON：top_left为左上形状和颜色，top_right为右上形状和颜色，bottom为下方形状和颜色，code为中央四位数字字符串。没有收到图片请明确说明，不要猜测。'},
        {'type':'image_url','image_url':{'url':'data:image/png;base64,'+base64.b64encode(png).decode()}}
    ]}]
}
request = urllib.request.Request(settings['LLM_BASE_URL'].rstrip('/')+'/chat/completions',
    data=json.dumps(payload).encode(), headers={'Content-Type':'application/json','Authorization':'Bearer '+settings['LLM_API_KEY']})
start = time.monotonic()
try:
    with urllib.request.urlopen(request, timeout=90) as response:
        message, returned_model, usage = '', None, None
        event_keys, provider_error = [], None
        for raw_line in response:
            line = raw_line.decode('utf-8').strip()
            if not line or line.startswith(('event:', ':')):
                continue
            data = line[5:].strip() if line.startswith('data:') else line
            if data == '[DONE]':
                break
            try:
                value = json.loads(data)
            except json.JSONDecodeError:
                continue
            if not isinstance(value, dict):
                continue
            if len(event_keys) < 3:
                event_keys.append(list(value.keys()))
            if value.get('error'):
                error = value['error']
                provider_error = str(error.get('message', 'Provider error') if isinstance(error, dict) else error)
                provider_error = provider_error.replace(settings['LLM_API_KEY'], '[redacted]')[:500]
            if isinstance(value.get('data'), dict):
                value = value['data']
            returned_model = value.get('model', returned_model)
            usage = value.get('usage') or usage
            for choice in value.get('choices', []):
                message += choice.get('delta', {}).get('content') or ''
                message += choice.get('message', {}).get('content') or ''
            if time.monotonic()-start > 150:
                break
        result = {'status':response.status,'requestedModel':settings['LLM_MODEL'],'returnedModel':returned_model,
                  'seconds':round(time.monotonic()-start,2),'answer':message,'expectedCode':code,
                  'codeMatched':code in message,'usage':usage, 'imageBytes':len(png),
                  'contentType':response.headers.get('Content-Type'), 'eventKeys':event_keys, 'providerError':provider_error}
except urllib.error.HTTPError as error:
    result = {'status':error.code,'error':'Provider rejected this image-input check; inspect its protocol/model support separately'}
except Exception as error:
    result = {'errorType':type(error).__name__,'error':'Image-input check did not complete'}
answer = result.get('answer', '').strip()
try:
    if answer.startswith('```'):
        answer = '\n'.join(answer.splitlines()[1:-1])
    parsed = json.loads(answer)
    expected = [('top_left', ('圆', 'circle'), ('红', 'red')),
                ('top_right', ('三角', 'triangle'), ('蓝', 'blue')),
                ('bottom', ('方', 'square'), ('绿', 'green'))]
    shapes_matched = all(any(shape in str(parsed.get(key, '')).lower() for shape in shapes)
                         and any(color in str(parsed.get(key, '')).lower() for color in colors)
                         for key, shapes, colors in expected)
    result['visionMatched'] = shapes_matched and str(parsed.get('code', '')) == code
except (json.JSONDecodeError, AttributeError):
    result['visionMatched'] = False
(directory / 'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(result,ensure_ascii=False))
if not result.get('visionMatched'):
    raise SystemExit(1)
