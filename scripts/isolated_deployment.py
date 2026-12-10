# 创建独立的 Compose 验收环境，配置临时端口和模型替身，等待服务就绪后跑流程，最后回收这次启动的资源。
"""Disposable deployment acceptance. Never reads .env or stops existing containers."""
import argparse
import json
import os
from pathlib import Path
import secrets
import socket
import subprocess
import time
import urllib.error
import urllib.request
import uuid
from backup_workspace import mysql_dump, archive_objects, object_volume, manifest
from fixture_models import FixtureModels, reading_flow, research_flow, wait_for

ROOT = Path(__file__).resolve().parents[1]


def free_port():
    with socket.socket() as listener:
        listener.bind(('127.0.0.1', 0))
        return listener.getsockname()[1]


def api(base, path, token=None, body=None, method='GET', expected=200):
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    request = urllib.request.Request(base + path, headers=headers, method=method,
        data=None if body is None else json.dumps(body).encode())
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            assert response.status == expected, (path, response.status, expected)
            return json.load(response)['data']
    except urllib.error.HTTPError as error:
        # Do not include response bodies, authentication headers or input in exceptions.
        raise AssertionError(f'{method} {path}: HTTP {error.code}, expected {expected}') from None


# 容器或进程已经启动时 HTTP 服务未必就绪。等待健康检查成功之后，后面的验收请求才有意义。
def wait_health(base, process):
    for _ in range(120):
        if process.poll() is not None:
            raise RuntimeError('Isolated backend exited; inspect its ignored runtime log')
        try:
            if api(base, '/health') == 'UP':
                return
        except (OSError, AssertionError):
            pass
        time.sleep(1)
    raise RuntimeError('Isolated backend did not become healthy')


def stop_process(process):
    if process and process.poll() is None:
        process.terminate()
        try:
            process.wait(timeout=25)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=10)


# 独立验收为这一次运行分配端口和连接配置，使应用、数据库以及模型替身都连到同一组测试服务。
def configuration(directory, ports, credentials):
    """Full independent spec avoids merging host bind mounts and fixed MQ ports."""
    broker = directory / 'broker.conf'
    broker.write_text('brokerClusterName=VideoDeskCluster\nbrokerName=videodesk-broker\nbrokerId=0\n'
        'brokerRole=ASYNC_MASTER\nflushDiskType=ASYNC_FLUSH\nbrokerIP1=127.0.0.1\n'
        f'listenPort={ports["broker"]}\nautoCreateTopicEnable=true\n', encoding='utf-8')
    services = {
        'mysql': {'image': 'mysql:8.0', 'environment': {
            'MYSQL_ROOT_PASSWORD': credentials['db'], 'MYSQL_DATABASE': 'videodesk',
            'MYSQL_USER': 'fixture', 'MYSQL_PASSWORD': credentials['db']},
            'ports': [f'127.0.0.1:{ports["mysql"]}:3306'], 'volumes': ['db:/var/lib/mysql'],
            'healthcheck': {'test': ['CMD-SHELL', 'MYSQL_PWD="$$MYSQL_ROOT_PASSWORD" mysqladmin ping -uroot --silent'],
                            'interval': '3s', 'timeout': '3s', 'retries': 40}},
        'redis': {'image': 'redis:7.4-alpine', 'ports': [f'127.0.0.1:{ports["redis"]}:6379'],
            'command': ['redis-server', '--appendonly', 'yes', '--requirepass', credentials['redis']],
            'volumes': ['redis:/data']},
        'minio': {'image': 'rustfs/rustfs:1.0.0@sha256:8cc9801755448b71a786705ce76692c77e14936cccd87cf2fc31842e58f4d1ff',
            'environment': {'RUSTFS_ACCESS_KEY': 'fixture', 'RUSTFS_SECRET_KEY': credentials['storage'],
                            'RUSTFS_CONSOLE_ENABLE': 'false', 'RUSTFS_OBS_LOGGER_LEVEL': 'error'},
            'ports': [f'127.0.0.1:{ports["storage"]}:9000'], 'command': ['/data'], 'volumes': ['objects:/data']},
        'qdrant': {'image': 'qdrant/qdrant:v1.18.2',
            'environment': {'QDRANT__SERVICE__API_KEY': credentials['vector']},
            'ports': [f'127.0.0.1:{ports["vector"]}:6333'], 'volumes': ['vectors:/qdrant/storage']},
        'namesrv': {'image': 'apache/rocketmq:5.3.4', 'command': 'sh mqnamesrv',
            'environment': {'JAVA_OPT_EXT': '-Xms128m -Xmx128m -Xmn64m'},
            'ports': [f'127.0.0.1:{ports["namesrv"]}:9876']},
        'broker': {'image': 'apache/rocketmq:5.3.4',
            'environment': {'JAVA_OPT_EXT': '-Xms192m -Xmx192m -Xmn64m'},
            'command': 'sh mqbroker -n namesrv:9876 -c /home/rocketmq/broker.conf',
            'ports': [f'127.0.0.1:{ports["broker"]}:{ports["broker"]}',
                      f'127.0.0.1:{ports["broker"]-2}:{ports["broker"]-2}'],
            'volumes': [f'{broker.as_posix()}:/home/rocketmq/broker.conf:ro',
                        'mq-store:/home/rocketmq/store', 'mq-logs:/home/rocketmq/logs'],
            'depends_on': ['namesrv']},
    }
    return {'services': services, 'volumes': {name: {} for name in
            ('db', 'redis', 'objects', 'restored-objects', 'vectors', 'mq-store', 'mq-logs')}}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--local-clean-fixture', action='store_true', required=True)
    parser.parse_args()
    jar = ROOT / 'server/target/videodesk-server-0.0.1-SNAPSHOT.jar'
    if not jar.is_file():
        raise SystemExit('Build the backend first: cd server && ./mvnw -B test package')
    project = 'videodesk-clean-' + uuid.uuid4().hex[:10]
    directory = ROOT / '.local' / project
    directory.mkdir(parents=True)
    ports = {key: free_port() for key in ('api', 'mysql', 'redis', 'storage', 'vector', 'namesrv', 'broker')}
    if len(set(ports.values()) | {ports['broker'] - 2}) != 8:
        raise SystemExit('Port allocation collided; rerun to select new ports')
    credentials = {key: secrets.token_hex(24) for key in ('db', 'redis', 'storage', 'vector')}
    compose_file = directory / 'compose.json'
    compose_file.write_text(json.dumps(configuration(directory, ports, credentials)), encoding='utf-8')
    compose_file.chmod(0o600)
    compose = ['docker', 'compose', '-p', project, '-f', str(compose_file)]
    models = FixtureModels()
    env = os.environ.copy()
    ffmpeg_dir = Path(env.get('FFMPEG_DIR') or ROOT / '.local/tools/ffmpeg-master-latest-linux64-gpl/bin')
    if ffmpeg_dir.is_dir():
        env['PATH'] = str(ffmpeg_dir) + os.pathsep + env['PATH']
    # Explicit overrides prevent ambient credentials/endpoints entering this fixture.
    env.update({'SERVER_ADDRESS': '127.0.0.1', 'SERVER_PORT': str(ports['api']),
        'DB_URL': f'jdbc:mysql://127.0.0.1:{ports["mysql"]}/videodesk?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC',
        'DB_USERNAME': 'fixture', 'DB_PASSWORD': credentials['db'],
        'REDIS_HOST': '127.0.0.1', 'REDIS_PORT': str(ports['redis']), 'REDIS_PASSWORD': credentials['redis'],
        'MINIO_ENDPOINT': f'http://127.0.0.1:{ports["storage"]}', 'MINIO_ACCESS_KEY': 'fixture',
        'MINIO_SECRET_KEY': credentials['storage'], 'MINIO_BUCKET': 'fixture',
        'QDRANT_URL': f'http://127.0.0.1:{ports["vector"]}', 'QDRANT_API_KEY': credentials['vector'],
        'ROCKETMQ_NAME_SERVER': f'127.0.0.1:{ports["namesrv"]}',
        'LLM_API_KEY': 'isolated-unused', 'LLM_BASE_URL': models.base + '/v1',
        'EMBEDDING_API_KEY': 'isolated-unused', 'EMBEDDING_BASE_URL': models.base + '/v1',
        'ASR_API_KEY': 'isolated-unused', 'ASR_URL': models.base + '/asr',
        'SILICONFLOW_API_KEY': '', 'AGENT_EVALUATION_ENABLED': 'false'})
    backend = None
    result = {}
    base = f'http://127.0.0.1:{ports["api"]}'
    with (directory / 'runtime.log').open('w', encoding='utf-8') as log:
        def run(args, **kwargs):
            return subprocess.run(args, stdout=log, stderr=log, check=True, **kwargs)

        def launch(transcription=True, flyway_target=None):
            command = ['java', '-Xmx256m', '-XX:ActiveProcessorCount=2', '-XX:+UseSerialGC', '-jar', str(jar),
                '--reading.outline.worker-enabled=false', '--reading.suggestions.worker-enabled=false',
                '--reading.questions.worker-enabled=true', '--research.reports.worker-enabled=true',
                '--transcription.worker-enabled=' + str(transcription).lower(),
                '--index.worker-enabled=false', '--analysis.outbox.enabled=' + str(flyway_target is None).lower()]
            if flyway_target is not None:
                command.append('--spring.flyway.target=' + str(flyway_target))
            return subprocess.Popen(command,
                cwd=ROOT, env=env, stdout=log, stderr=log)

        def sql(query):
            response = subprocess.run(compose + ['exec', '-T', 'mysql', 'sh', '-c',
                'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --batch --skip-column-names "${MYSQL_DATABASE:-videodesk}"'],
                input=query, text=True, capture_output=True, check=True)
            return response.stdout.strip()

        try:
            run(compose + ['config', '--quiet'])
            run(compose + ['run', '--rm', '--no-deps', '--user', 'root', '--entrypoint', 'sh', 'broker', '-c',
                'mkdir -p /home/rocketmq/store /home/rocketmq/logs && chown -R 3000:3000 /home/rocketmq/store /home/rocketmq/logs'])
            run(compose + ['up', '--wait', '--wait-timeout', '180'])
            for _ in range(60):
                probe = subprocess.run(compose + ['exec', '-T', 'broker', 'sh', '-c',
                    '$ROCKETMQ_HOME/bin/mqadmin clusterList -n namesrv:9876'], capture_output=True, text=True)
                if probe.returncode == 0 and 'videodesk-broker' in probe.stdout:
                    break
                time.sleep(2)
            else:
                raise RuntimeError('Isolated broker registration timed out')
            for topic in ('videodesk-analysis-topic', 'videodesk-analysis-dead-topic'):
                run(compose + ['exec', '-T', 'broker', 'sh', '-c',
                    f'$ROCKETMQ_HOME/bin/mqadmin updateTopic -n namesrv:9876 -c VideoDeskCluster -t {topic}'])
            # Reproduce the exact target V13 history before applying the new forward migration.
            backend = launch(transcription=False, flyway_target=13)
            wait_health(base, backend)
            assert int(sql('SELECT COUNT(*) FROM flyway_schema_history WHERE success=1;')) == 13
            history = sql('SELECT version,checksum FROM flyway_schema_history WHERE success=1 ORDER BY installed_rank;')
            assert sql("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='media_index_state' AND column_name='chunks_json';") == '0'
            probe = sql("INSERT INTO users(username,password,nickname) VALUES('schema_upgrade_fixture','not-a-login-secret','Schema upgrade fixture');"
                "SET @uid=LAST_INSERT_ID();"
                "INSERT INTO media_files(user_id,filename,status,file_path,transcript_text) VALUES(@uid,'schema.mp4','UPLOADED','schema-fixture','preserved transcript');"
                "SET @mid=LAST_INSERT_ID();"
                "INSERT INTO media_index_state(media_id,chunker_version,status,source_version) VALUES(@mid,'five-minute-v1','READY','legacy-v13-source');"
                "SELECT CONCAT(@uid,':',@mid);")
            probe_user, probe_media = map(int,probe.split(':'))
            stop_process(backend)
            backend = launch(transcription=False)
            wait_health(base, backend)
            assert sql('SELECT version,checksum FROM flyway_schema_history WHERE success=1 AND CAST(version AS UNSIGNED)<=13 ORDER BY installed_rank;') == history
            assert sql(f"SELECT CONCAT(source_version,':',chunks_json IS NULL) FROM media_index_state WHERE media_id={probe_media};") == 'legacy-v13-source:1'
            assert sql(f'SELECT transcript_text FROM media_files WHERE id={probe_media};') == 'preserved transcript'
            sql(f'DELETE FROM media_files WHERE id={probe_media}; DELETE FROM users WHERE id={probe_user};')
            # Exercise the real Servlet filter before unauthenticated multipart GET parsing.
            blocked = urllib.request.Request(base + '/health', headers={'Content-Type': 'multipart/form-data; boundary=fixture'})
            try:
                urllib.request.urlopen(blocked, timeout=10)
                raise AssertionError('multipart GET must be rejected before parsing')
            except urllib.error.HTTPError as error:
                assert error.code == 415
            account = {'username': 'fixture_' + uuid.uuid4().hex[:12],
                       'password': secrets.token_urlsafe(24), 'nickname': 'VideoDesk 自制演示'}
            api(base, '/user/register', body=account, method='POST')
            token = api(base, '/user/login', body=account, method='POST')['token']
            assert api(base, '/media/list', token) == []
            assert api(base, '/research/projects', token) == []
            source = directory / 'videodesk-original.mp4'
            run(['ffmpeg', '-y', '-hide_banner', '-loglevel', 'error', '-f', 'lavfi', '-i',
                 'color=c=0x182632:s=640x360:r=10:d=4', '-f', 'lavfi', '-i', 'sine=frequency=440:duration=4',
                 '-c:v', 'libx264', '-c:a', 'aac', '-pix_fmt', 'yuv420p', str(source)], env=env)
            # Use Python multipart to keep authentication out of child command arguments.
            boundary = 'fixture' + uuid.uuid4().hex
            payload = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="videodesk-original.mp4"\r\n'
                       'Content-Type: video/mp4\r\n\r\n').encode() + source.read_bytes() + f'\r\n--{boundary}--\r\n'.encode()
            request = urllib.request.Request(base + '/media/upload', data=payload,
                headers={'Authorization': 'Bearer ' + token, 'Content-Type': 'multipart/form-data; boundary=' + boundary})
            with urllib.request.urlopen(request, timeout=60) as response:
                media = json.load(response)['data']['id']
            upload_session = api(base, '/media/init-upload?filename=original.mp4&totalChunks=1', token, method='POST')
            chunk = urllib.request.Request(base + f'/media/upload-chunk?uploadId={upload_session}&chunkIndex=0&totalChunks=1',
                data=payload, headers=dict(request.header_items()))
            with urllib.request.urlopen(chunk, timeout=60) as response:
                assert response.status == 200
            assert api(base, '/media/upload-status?uploadId=' + upload_session, token) == [0]
            for _ in range(2):
                api(base, '/media/upload-session?uploadId=' + upload_session, token, method='DELETE')
            assert len(api(base, '/media/list', token)) == 1

            def restart_queued_transcription():
                nonlocal backend
                assert api(base, f'/analysis/transcription-status?id={media}', token)['state'] == 'QUEUED'
                stop_process(backend)
                backend = launch()
                wait_health(base, backend)
            reading_flow(api, base, token, media, restart_queued_transcription)
            bundle = api(base, f'/media/{media}/reading/subtitles', token, {'filename': 'videodesk-original.srt',
                'content': '1\n00:00:00,250 --> 00:00:03,500\n每条研究结论都应保留来源，并由人核验。', 'baseRevision': 0}, 'POST')
            details = {'name': 'VideoDesk 自制演示', 'question': '如何让视频研究结论可核验？'}
            evidence = {'mediaId': media, 'startMs': 250, 'endMs': 3500, 'source': 'SUBTITLE',
                        'quote': '每条研究结论都应保留来源，并由人核验。', 'subtitleVersion': bundle['version']}
            adoption = {'newProject': details, 'creationKey': str(uuid.uuid4()), 'evidence': evidence}
            card = api(base, '/research/projects/reading-adoptions', token, adoption, 'POST')
            research = card['projectId']
            assert api(base, '/research/projects/reading-adoptions', token, adoption, 'POST')['id'] == card['id']
            assert len(api(base, '/research/projects', token)) == 1
            assert card['sourceVersion'] == bundle['version']
            report_path, revision_number = research_flow(api, base, token, media, research, card)
            settings = {'details': {**details, 'question': '新的研究问题'}, 'archived': True, 'version': 0}
            changed = api(base, f'/research/projects/{research}', token, settings, 'PATCH')
            assert changed['archived'] and changed['version'] == 1
            frozen_report = api(base, report_path, token)
            assert frozen_report['snapshot']['question'] == details['question']
            restored_settings = {**settings, 'archived': False, 'version': 1}
            api(base, f'/research/projects/{research}', token, restored_settings, 'PATCH')

            # Separate account exercises normal admission limits for two model jobs.
            agent_account = {**account, 'username': 'agent_' + uuid.uuid4().hex[:12]}
            api(base, '/user/register', body=agent_account, method='POST')
            agent_token = api(base, '/user/login', body=agent_account, method='POST')['token']
            request.add_header('Authorization', 'Bearer ' + agent_token)
            with urllib.request.urlopen(request, timeout=60) as response:
                agent_media = json.load(response)['data']['id']
            query = f'?id={agent_media}&goal=verify&mode=GENERAL'

            def analyze():
                api(base, '/analysis/ai' + query, agent_token, method='POST', expected=202)
                wait_for(lambda: api(base, '/analysis/analysis-status' + query, agent_token),
                         lambda result: result['state'] == 'COMPLETED', 'versioned analysis')

            analyze()
            read_path = f'/media/{agent_media}/reading'
            original = api(base, read_path, agent_token)
            assert original['analysis'] and original['chapters'][0]['commentary']
            api(base, '/analysis/ai' + query, agent_token, method='POST', expected=200)
            models.transcript += ' Second revision.'
            api(base, f'/media/{agent_media}/reparse', agent_token, method='POST', expected=202)
            wait_for(lambda: api(base, f'/media/{agent_media}/processing', agent_token),
                     lambda job: job['kind'] == 'REPARSE' and job['state'] == 'COMPLETED', 'explicit reparse')
            updated = api(base, read_path, agent_token)
            assert updated['sourceVersion'] != original['sourceVersion'] and not updated.get('analysis')
            assert updated['legacyAnalysis'] and not any(chapter['commentary'] for chapter in updated['chapters'])
            analyze()
            assert api(base, read_path, agent_token)['analysis']
            entries = api(base, read_path + '/history', agent_token)
            assert entries and entries[0]['goal'] and entries[0]['savedAt']
            assert updated['legacyAnalysis'] == api(base, read_path + '/history/' + entries[0]['id'], agent_token)
            expected = len(list((ROOT / 'server/src/main/resources/db/migration').glob('V*__*.sql')))
            assert int(sql('SELECT COUNT(*) FROM flyway_schema_history WHERE success=1;')) == expected
            wait_for(lambda: sql(f"SELECT COUNT(*) FROM analysis_outbox WHERE media_id={int(agent_media)} AND status='DONE'"),
                     lambda count: count == '2', 'both analysis deliveries acknowledged')
            # Run SQL contract checks only against this isolated fixture database.
            stop_process(backend)
            backup = directory / 'backup'
            backup.mkdir(mode=0o700)
            mysql_dump(compose, backup / 'database.sql')
            archive_objects(object_volume(compose), backup / 'objects.tar')
            before = manifest(backup)
            # Destructive recovery checks are confined to this newly-created fixture project.
            assert project.startswith('videodesk-clean-')
            sql(f'DELETE FROM research_evidence WHERE id={int(card["id"])};')
            with (backup / 'database.sql').open('rb') as dump:
                run(compose + ['exec', '-T', 'mysql', 'sh', '-c',
                    'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot'], stdin=dump)
            restored_volume = project + '_restored-objects'
            run(['docker', 'volume', 'create', '--label', 'com.docker.compose.project=' + project, restored_volume])
            with (backup / 'objects.tar').open('rb') as archive:
                run(['docker', 'run', '--rm', '-i', '--network', 'none', '-v', restored_volume + ':/restore',
                     'redis:7.4-alpine', 'tar', '-xf', '-', '-C', '/restore'], stdin=archive)
            config = json.loads(compose_file.read_text(encoding='utf-8'))
            config['services']['minio']['volumes'] = ['restored-objects:/data']
            compose_file.write_text(json.dumps(config), encoding='utf-8')
            run(compose + ['up', '-d', '--force-recreate', 'minio'])
            assert manifest(backup) == before
            run(['java', '-Xmx192m', '-XX:ActiveProcessorCount=2', '-XX:+UseSerialGC',
                '-Dloader.path=' + str(ROOT / 'server/target/test-classes'),
                '-Dloader.main=io.github.jzcool666.videodesk.research.report.ReportDatabaseProbe',
                '-cp', str(jar), 'org.springframework.boot.loader.launch.PropertiesLauncher', '--local-fixtures'], env=env)
            backend = launch()
            wait_health(base, backend)
            token = api(base, '/user/login', body=account, method='POST')['token']
            saved = api(base, f'/research/projects/{research}/evidence', token)
            assert len(saved) == 1 and saved[0]['id'] == card['id']
            restored_report = api(base, report_path + f'/revisions/{revision_number}', token)
            assert restored_report['status'] == 'CONFIRMED'
            result = {'migrations': expected, 'registration': True, 'upload': True, 'subtitleEvidence': True,
                      'databaseContracts': True, 'restartPersistence': True, 'backupRestore': True, 'paidModelCalls': 0,
                      'existingContainersUntouched': True}
            result.update({'sourceQuestion': True, 'projectSearch': True, 'reportRevisionExport': True,
                           'queuedTranscriptionRestart': True, 'discardChunkUpload': True,
                           'atomicReadingAdoption': True, 'archivedProjectSnapshot': True,
                           'versionedAnalysisReparse': True, 'archivedAnalysisReadback': True,
                           'upgradeFromTargetV13': True, 'originalFlywayChecksumsPreserved': True,
                           'modelProtocol': 'loopback deterministic fixtures', 'fixtureProtocolRequests': models.calls})
        finally:
            stop_process(backend)
            models.close()
            # Resolve labels before removal; all paths and volumes belong to this random project.
            assert project.startswith('videodesk-clean-') and len(project) == 26
            ids = subprocess.check_output(compose + ['ps', '-aq'], text=True).split()
            for container in ids:
                label = subprocess.check_output(['docker', 'inspect', '-f',
                    '{{index .Config.Labels "com.docker.compose.project"}}', container], text=True).strip()
                if label != project:
                    raise RuntimeError('Refusing to remove a container from another project')
            run(compose + ['down', '--volumes', '--remove-orphans'])
            # Generated credentials are no longer needed after isolated volumes are removed.
            compose_file.unlink(missing_ok=True)
    (ROOT / '.local/clean-deployment-result.json').write_text(json.dumps(result, indent=2), encoding='utf-8')
    print('PASS isolated deployment, SQL contracts and restart persistence; zero paid calls')


if __name__ == '__main__':
    main()
