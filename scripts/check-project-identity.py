# 检查包路径、项目配置、文档链接和登记过的迁移摘要。这也解释了为什么历史 SQL 的说明需要另处维护。
"""Check owned package layout, project metadata, storage writes and documentation links."""
import json
import hashlib
from pathlib import Path
import re
import subprocess
from urllib.parse import unquote
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = 'io.github.jzcool666.videodesk'


def check():
    failures = []
    tracked = subprocess.check_output(['git','ls-files','-z'],cwd=ROOT).decode().split('\0')
    files = [ROOT/name for name in tracked if name and (ROOT/name).is_file()]
    java = []
    for tree in ('main','test'):
        base = ROOT/f'server/src/{tree}/java'
        for file in base.rglob('*.java'):
            java.append(file)
            text = file.read_text(encoding='utf-8-sig')
            match = re.search(r'^package\s+([\w.]+);',text,re.M)
            expected = '.'.join(file.relative_to(base).parts[:-1])
            if not match or match[1] != expected or not expected.startswith(PACKAGE):
                failures.append(str(file.relative_to(ROOT))+': package/layout mismatch')
            if 'com.example.server' in text:
                failures.append(str(file.relative_to(ROOT))+': old namespace')
            if any(expected == PACKAGE+'.'+old or expected.startswith(PACKAGE+'.'+old+'.') for old in ('service','utils','consumer')):
                failures.append(str(file.relative_to(ROOT))+': obsolete horizontal package retained')
            if tree == 'main':
                for key in re.finditer(r'"(?:auth:session:|auth:login-failures:|analysis:|agent:checkpoint:|agent:feedback:|agent:trace:|lock:|limit:ai:|followup:history:|upload:chunked:|media:md5:|media:list:|transcription:(?:active|state):)[^"\n]*"',text):
                    if not text[:key.start()].rstrip().endswith('RedisKeys.key('):
                        failures.append(str(file.relative_to(ROOT))+': Redis key bypasses VideoDesk namespace')
    ns = {'p':'http://maven.apache.org/POM/4.0.0'}
    pom = ET.parse(ROOT/'server/pom.xml')
    if pom.findtext('p:groupId',namespaces=ns) != 'io.github.jzcool666' or pom.findtext('p:artifactId',namespaces=ns) != 'videodesk-server':
        failures.append('Maven identity mismatch')
    if json.loads((ROOT/'client/package.json').read_text())['name'] != 'videodesk-client':
        failures.append('Frontend package name mismatch')
    if json.loads((ROOT/'extension/manifest.json').read_text(encoding='utf-8'))['name'] != 'VideoDesk':
        failures.append('Extension brand mismatch')
    events = (ROOT/'server/src/main/java/io/github/jzcool666/videodesk/infrastructure/events/TaskEventService.java').read_text(encoding='utf-8')
    if 'REDIS_CHANNEL = "videodesk:task-events"' not in events:
        failures.append('Redis event channel mismatch')
    migration_root = ROOT/'server/src/main/resources/db/migration'
    history = json.loads((ROOT/'scripts/migration-history.json').read_text(encoding='utf-8'))
    for name,expected in history['sha256_lf'].items():
        path = migration_root/name
        actual = hashlib.sha256(path.read_bytes().replace(b'\r\n',b'\n')).hexdigest() if path.is_file() else None
        if actual != expected:failures.append(name+': executed migration was changed or removed')
    versions = [re.match(r'V(\d+)__',p.name)[1] for p in migration_root.glob('V*__*.sql')]
    if len(versions) != len(set(versions)):failures.append('Duplicate Flyway migration version')
    for file in (ROOT/'client/src').rglob('*.js'):
        if file.name.endswith('.test.js') or file.name == 'storage.js': continue
        if 'localStorage.setItem(' in file.read_text(encoding='utf-8'):
            failures.append(str(file.relative_to(ROOT))+': browser writes bypass the namespace adapter')
    for file in files:
        if file.suffix != '.md': continue
        text = file.read_text(encoding='utf-8-sig')
        # Code examples such as `[00:30](...)` are not repository links.
        visible = []
        fence = None
        for line in text.splitlines():
            marker = re.match(r'^\s*(`{3,}|~{3,})',line)
            if marker:
                if fence is None: fence = marker[1][0]
                elif marker[1][0] == fence: fence = None
                continue
            if fence is None: visible.append(re.sub(r'(`+).*?\1','',line))
        text = '\n'.join(visible)
        for target in re.findall(r'!?\[[^\]\n]*\]\(([^)]+)\)',text):
            target = target.split(' "',1)[0].strip('<>')
            if re.match(r'^(https?://|mailto:|#)',target):continue
            path = unquote(target.split('#',1)[0])
            if path and not (file.parent/path).exists():
                failures.append(str(file.relative_to(ROOT))+': missing '+target)
    return {'trackedFiles':len(files),'javaFiles':len(java),'failures':failures}


if __name__ == '__main__':
    result = check()
    print(json.dumps(result,ensure_ascii=False,indent=2))
    if result['failures']:raise SystemExit(1)
