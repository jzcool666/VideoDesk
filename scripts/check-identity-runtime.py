# 在临时 Redis 中放入测试键来检查新旧命名空间兼容性。对照迁移前后的值和剩余有效时间阅读。
"""Verify namespace compatibility using one disposable Redis container; existing deployments are untouched."""
import json
import base64
import hashlib
import os
from pathlib import Path
import secrets
import subprocess
import time
import uuid
from migrate_redis_namespace import Redis, migrate

ROOT = Path(__file__).resolve().parents[1]


def main():
    name = 'videodesk-identity-' + uuid.uuid4().hex[:10]
    password = secrets.token_hex(24)
    env = os.environ.copy()
    env['REDIS_PASSWORD'] = password
    env['REDIS_HOST'] = '127.0.0.1'
    directory = ROOT/'.local'/name
    directory.mkdir(parents=True)
    log = (directory/'runtime.log').open('w')
    client = None
    created = False
    try:
        # Password is injected through the environment, never placed on the host command line.
        subprocess.run(['docker','run','-d','--name',name,'--label','videodesk.fixture='+name,
            '-e','REDIS_PASSWORD','-p','127.0.0.1::6379','redis:7.4-alpine','sh','-c',
            'exec redis-server --requirepass "$REDIS_PASSWORD"'],env=env,stdout=log,stderr=log,check=True)
        created = True
        mapping = json.loads(subprocess.check_output(['docker','inspect',name]))[0]['NetworkSettings']['Ports']['6379/tcp'][0]
        env['REDIS_PORT'] = mapping['HostPort']
        for _ in range(30):
            try:
                client = Redis('127.0.0.1', env['REDIS_PORT'], password)
                break
            except (OSError,RuntimeError): time.sleep(.25)
        if client is None: raise RuntimeError('Isolated Redis did not become ready')
        digest = base64.urlsafe_b64encode(hashlib.sha256(b'videodesk-namespace-fixture-token-000000').digest()).rstrip(b'=')
        session_key = b'auth:session:' + digest
        client.command('SET',session_key,'7','PX',60000)
        client.command('HSET','agent:checkpoint:7','context','{"source":"fixture"}')
        client.command('SADD','agent:checkpoint:7:goals','agent:checkpoint:7:goal:digest')
        client.command('PEXPIRE','agent:checkpoint:7:goals',60000)
        client.command('SADD','agent:trace:task:7:goals','agent:trace:task:7:digest')
        client.command('LPUSH','followup:history:7:digest','saved history')
        client.command('SADD','upload:chunked:fixture:parts','0','1')
        client.command('SET','unrelated:keep','untouched')
        before_ttl = client.command('PTTL',session_key)
        dry = migrate(client)
        assert dry['wouldCopy'] == 6 and client.command('EXISTS',b'videodesk:'+session_key) == 0
        result = migrate(client,True)
        assert result['copied'] == 6 and result['conflicts'] == 0
        assert 0 < client.command('PTTL',b'videodesk:'+session_key) <= before_ttl
        assert client.command('GET',session_key) == b'7'
        assert client.command('HGET','videodesk:agent:checkpoint:7','context') == b'{"source":"fixture"}'
        assert client.command('PTTL','videodesk:agent:checkpoint:7') == -1
        assert client.command('SMEMBERS','videodesk:agent:checkpoint:7:goals') == [b'videodesk:agent:checkpoint:7:goal:digest']
        assert client.command('SMEMBERS','videodesk:agent:trace:task:7:goals') == [b'videodesk:agent:trace:task:7:digest']
        assert 0 < client.command('PTTL','videodesk:agent:checkpoint:7:goals') <= 60000
        assert client.command('LRANGE','videodesk:followup:history:7:digest',0,-1) == [b'saved history']
        assert client.command('SCARD','videodesk:upload:chunked:fixture:parts') == 2
        assert client.command('GET','unrelated:keep') == b'untouched'
        assert migrate(client,True)['alreadyEqual'] == 6
        client.command('SET',b'videodesk:'+session_key,'different')
        assert migrate(client,True)['conflicts'] == 1
        assert client.command('GET',b'videodesk:'+session_key) == b'different'
        client.command('SET',b'videodesk:'+session_key,'7')
        client.command('PEXPIRE',b'videodesk:'+session_key,30000)
        subprocess.run(['java','-Xmx192m','-XX:ActiveProcessorCount=2',
            '-Dloader.path='+str(ROOT/'server/target/test-classes'),
            '-Dloader.main=io.github.jzcool666.videodesk.infrastructure.events.RedisNamespaceProbe',
            '-cp',str(ROOT/'server/target/videodesk-server-0.0.1-SNAPSHOT.jar'),
            'org.springframework.boot.loader.launch.PropertiesLauncher','--isolated-fixture'],env=env,
            stdout=log,stderr=log,check=True)
        summary={'dryRun':True,'copyAndTtl':True,'indexReferences':True,'originalKeysKept':True,
                 'replay':True,'conflictNotOverwritten':True,'migratedLogin':True,'pubSubChannel':True}
        (ROOT/'.local/identity-runtime-result.json').write_text(json.dumps(summary,indent=2),encoding='utf-8')
        print('PASS Redis migration, TTL, index references, conflict safety, login and event channel')
    finally:
        if client: client.close()
        if created:
            label = subprocess.check_output(['docker','inspect','-f','{{index .Config.Labels "videodesk.fixture"}}',name],text=True).strip()
            if label != name or not name.startswith('videodesk-identity-'):
                raise RuntimeError('Refusing cleanup outside the disposable fixture')
            subprocess.run(['docker','rm','-f',name],stdout=log,stderr=log,check=True)
        log.close()


if __name__ == '__main__':main()
