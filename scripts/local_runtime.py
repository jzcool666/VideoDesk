# 读取本地配置后启动指定组件。先看 main 选择的是后端、语音服务还是前端，再跟到实际子进程的启动参数。
"""Run the local backend, ASR or frontend with configuration parsed as data."""
import argparse
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]


def local_container(service):
    """Compose v2 container name after the caller loads its local deployment configuration."""
    return f"{os.environ.get('COMPOSE_PROJECT_NAME', 'videodesk')}-{service}-1"


def load_environment(configuration=None):
    for line in Path(configuration or ROOT / '.env').read_text(encoding='utf-8-sig').splitlines():
        if not line.strip() or line.lstrip().startswith('#'):
            continue
        key, separator, value = line.partition('=')
        if not separator or not key.strip().replace('_', '').isalnum():
            raise ValueError('Invalid .env entry')
        value = value.strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in "'\"":
            value = value[1:-1]
        os.environ[key.strip()] = value


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--env-file', type=Path, action='append',
                        help='Existing private configuration; repeat for explicit deployment overrides (last wins)')
    parser.add_argument('service', choices=('backend', 'asr', 'client'))
    args = parser.parse_args()
    for configuration in args.env_file or [None]:
        load_environment(configuration)
    os.chdir(ROOT)
    if args.service == 'backend':
        ffmpeg = Path(os.environ.get('FFMPEG_DIR') or ROOT / '.local/tools/ffmpeg-master-latest-linux64-gpl/bin')
        if ffmpeg.is_dir():
            os.environ['PATH'] = str(ffmpeg) + os.pathsep + os.environ['PATH']
        try:
            probe=subprocess.run(['ffmpeg','-hide_banner','-h','full'],text=True,capture_output=True,timeout=15,check=True)
            if '-fps_mode' not in probe.stdout+probe.stderr:
                raise RuntimeError('FFmpeg lacks -fps_mode; install a compatible version or use .local/tools/ffmpeg-master-latest-linux64-gpl/bin')
        except (FileNotFoundError,subprocess.SubprocessError) as error:
            raise RuntimeError('A working FFmpeg with -fps_mode is required for video frames') from error
        command = ['java', '-Xmx512m', '-XX:ActiveProcessorCount=4', '-jar', 'server/target/videodesk-server-0.0.1-SNAPSHOT.jar']
    elif args.service == 'asr':
        command = [os.environ.get('LOCAL_ASR_PYTHON', sys.executable), 'scripts/local_asr.py']
    else:
        command = ['npm.cmd' if os.name == 'nt' else 'npm', 'run', 'dev', '--', '--host', '127.0.0.1', '--strictPort']
        os.chdir(ROOT / 'client')
    raise SystemExit(subprocess.call(command))


if __name__ == '__main__':
    main()
