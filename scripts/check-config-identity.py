# 用 Compose 渲染后的配置检查默认服务名称与旧部署覆盖项，验证配置时不需要启动服务。
"""Validate new deployment defaults and existing-resource overrides without starting services."""
import json
import os
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def rendered(overrides):
    env = os.environ.copy()
    for name in ('COMPOSE_PROJECT_NAME','VIDEODESK_MYSQL_VOLUME','VIDEODESK_REDIS_VOLUME',
                 'VIDEODESK_VECTOR_VOLUME','VIDEODESK_OBJECT_VOLUME','MYSQL_DATABASE','ROCKETMQ_BROKER_CONFIG'):
        env.pop(name,None)
    env.update(overrides)
    return json.loads(subprocess.check_output(['docker','compose','--env-file','.env.example',
        '-f','docker-compose.yml','-f','compose.local-storage.yml','config','--format','json'],cwd=ROOT,env=env))


def main():
    fresh = rendered({})
    assert fresh['name'] == 'videodesk'
    assert fresh['services']['mysql']['environment']['MYSQL_DATABASE'] == 'videodesk'
    for kind in ('mysql','redis','vector','object'):
        assert fresh['volumes'][kind+'-data']['name'] == 'videodesk_'+kind+'-data'
    legacy = rendered({'COMPOSE_PROJECT_NAME':'videodesk-existing','MYSQL_DATABASE':'media_db',
        'VIDEODESK_MYSQL_VOLUME':'existing-mysql','VIDEODESK_REDIS_VOLUME':'existing-redis',
        'VIDEODESK_VECTOR_VOLUME':'existing-vector','VIDEODESK_OBJECT_VOLUME':'existing-object',
        'ROCKETMQ_BROKER_CONFIG':'./rocketmq/broker.compat.conf'})
    assert legacy['name'] == 'videodesk-existing'
    assert legacy['services']['mysql']['environment']['MYSQL_DATABASE'] == 'media_db'
    for kind in ('mysql','redis','vector','object'):
        assert legacy['volumes'][kind+'-data']['name'] == 'existing-'+kind
    broker = legacy['services']['rmqbroker']['volumes']
    assert any(Path(mount.get('source','')).name == 'broker.compat.conf' for mount in broker)
    print('PASS VideoDesk defaults and explicit database, volume, project and broker compatibility overrides')


if __name__ == '__main__':main()
