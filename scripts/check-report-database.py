# 启动 Java 端 ReportDatabaseProbe 检查真实数据库。连接配置由外部传入，断言写在探针类里。
"""Run the compiled Java repository probe with local credentials, without printing them."""
import os
from pathlib import Path
import subprocess
import sys
from local_runtime import load_environment, ROOT

if sys.argv[1:] != ['--local-fixtures']:
    raise SystemExit('Stop the backend first; usage: python3 scripts/check-report-database.py --local-fixtures')
load_environment()
os.chdir(ROOT)
running=subprocess.check_output(['ps','-eo','args'],text=True)
if any(line.startswith('java ') and '-jar server/target/videodesk-server-0.0.1-SNAPSHOT.jar' in line for line in running.splitlines()):
    raise SystemExit('Stop the application backend so its worker cannot claim fixture reports')
raise SystemExit(subprocess.call(['java','-Xmx256m','-XX:ActiveProcessorCount=2',
 '-Dloader.path=server/target/test-classes','-Dloader.main=io.github.jzcool666.videodesk.research.report.ReportDatabaseProbe',
 '-cp','server/target/videodesk-server-0.0.1-SNAPSHOT.jar','org.springframework.boot.loader.launch.PropertiesLauncher','--local-fixtures']))
