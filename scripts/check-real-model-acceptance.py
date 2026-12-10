# 显式运行真实模型验收的脚本入口，使用专门构造的材料，实际请求在 Java 的 RealModelAcceptance 里。
"""Explicit opt-in: at most three paid requests using only self-authored text/image."""
import os
from pathlib import Path
import subprocess
import sys
from local_runtime import ROOT, load_environment

if sys.argv[1:] not in [['--self-authored-model-fixture'], ['--self-authored-report-fixture']]:
    raise SystemExit('Use --self-authored-model-fixture to opt into up to three provider requests')
report_only = sys.argv[1:] == ['--self-authored-report-fixture']
if (ROOT / ('.local/real-report-acceptance.json' if report_only else '.local/real-model-acceptance.json')).exists():
    raise SystemExit('A result already exists; inspect it before explicitly planning another paid run')
load_environment()
os.chdir(ROOT)
raise SystemExit(subprocess.call(['java','-Xmx192m','-XX:ActiveProcessorCount=2','-XX:+UseSerialGC',
    '-Dloader.path=server/target/test-classes','-Dloader.main=io.github.jzcool666.videodesk.reading.RealModelAcceptance',
    '-cp','server/target/videodesk-server-0.0.1-SNAPSHOT.jar','org.springframework.boot.loader.launch.PropertiesLauncher',
    sys.argv[1]]))
