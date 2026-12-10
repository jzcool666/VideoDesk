# 备份前先停止业务写入，以便数据库转储和对象文件来自同一时点。main 把这些产物和校验信息组织为备份清单。
"""Backup a quiesced Compose deployment without exposing database credentials."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess


def mysql_dump(compose, destination):
    with Path(destination).open('wb') as output:
        subprocess.run(compose + ['exec', '-T', 'mysql', 'sh', '-c',
            'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction '
            '--set-gtid-purged=OFF --no-tablespaces --databases "${MYSQL_DATABASE:-videodesk}"'], stdout=output, check=True)


def object_volume(compose, service='minio'):
    container = subprocess.check_output(compose + ['ps', '-q', service], text=True).strip()
    metadata = json.loads(subprocess.check_output(['docker', 'inspect', container], text=True))[0]
    mounts = [m for m in metadata['Mounts'] if m['Destination'] == '/data' and m['Type'] == 'volume']
    if len(mounts) != 1:
        raise RuntimeError('Object backup requires exactly one named volume mounted at /data')
    return mounts[0]['Name']


def archive_objects(volume, destination):
    destination = Path(destination).resolve()
    with destination.open('wb') as output:
        subprocess.run(['docker', 'run', '--rm', '--network', 'none', '--read-only',
            '-v', volume + ':/source:ro', 'redis:7.4-alpine',
            'tar', '-cf', '-', '-C', '/source', '.'], stdout=output, check=True)


def file_digest(path):
    digest = hashlib.sha256()
    with path.open('rb') as source:
        for block in iter(lambda: source.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()


# 数据库转储和对象归档生成之后计算摘要，恢复前可据此核对备份文件是否完整。
def manifest(directory):
    return {name: file_digest(directory / name)
            for name in ('database.sql', 'objects.tar')}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--project', required=True)
    parser.add_argument('--compose', action='append', required=True)
    parser.add_argument('--destination', type=Path, required=True)
    parser.add_argument('--quiesced', action='store_true', required=True,
        help='Confirm application writes and workers have been stopped; infrastructure stays running')
    args = parser.parse_args()
    directory = args.destination.resolve()
    if directory.exists():
        raise SystemExit('Use a new backup directory; existing backups are never overwritten')
    compose = ['docker', 'compose', '-p', args.project]
    for file in args.compose:
        compose += ['-f', str(Path(file).resolve())]
    directory.mkdir(parents=True, mode=0o700)
    mysql_dump(compose, directory / 'database.sql')
    archive_objects(object_volume(compose), directory / 'objects.tar')
    data = {'project': args.project, 'sha256': manifest(directory),
            'instructions': 'Restore only into isolated empty infrastructure first; restore MySQL and object storage together.'}
    (directory / 'manifest.json').write_text(json.dumps(data, indent=2), encoding='utf-8')
    for file in directory.iterdir():
        file.chmod(0o600)
    print('Backup complete; keep this private and validate recovery in an isolated environment.')


if __name__ == '__main__':
    main()
