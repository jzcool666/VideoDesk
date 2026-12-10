# 干净部署验收的命令入口。具体创建临时环境、运行检查和回收资源的过程见 isolated_deployment.py。
"""Run deployment acceptance in an isolated Compose project."""
from isolated_deployment import main

if __name__ == "__main__":
    main()
