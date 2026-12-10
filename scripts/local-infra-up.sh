#!/usr/bin/env bash
# 叠加基础 Compose 和本机存储配置来启动基础服务。
# 跟着 compose 参数可以找到数据卷以及消息队列配置的来源。
set -euo pipefail
cd "$(dirname "$0")/.."
compose=(docker compose --env-file .env -f docker-compose.yml -f compose.local-storage.yml)
mapfile -t mq_settings < <(python3 -c 'from scripts.local_runtime import load_environment; import os; load_environment(); print("\n".join(os.environ.get(k,d) for k,d in [("ROCKETMQ_CLUSTER","VideoDeskCluster"),("ROCKETMQ_BROKER_NAME","videodesk-broker"),("ROCKETMQ_ANALYSIS_TOPIC","videodesk-analysis-topic"),("ROCKETMQ_ANALYSIS_DEAD_TOPIC","videodesk-analysis-dead-topic")]))')
[[ "${#mq_settings[@]}" == 4 ]] || { echo 'Invalid RocketMQ settings' >&2; exit 1; }
for setting in "${mq_settings[@]}"; do
  [[ "$setting" =~ ^[A-Za-z0-9._-]+$ ]] || { echo 'Invalid RocketMQ resource name' >&2; exit 1; }
done
"${compose[@]}" config --quiet
"${compose[@]}" run --rm --no-deps --user root --entrypoint sh rmqbroker -c \
  'mkdir -p /home/rocketmq/store /home/rocketmq/logs && chown -R 3000:3000 /home/rocketmq/store /home/rocketmq/logs'
"${compose[@]}" up --wait --wait-timeout 180
ready=false
for attempt in $(seq 1 30); do
  if "${compose[@]}" exec -T rmqbroker sh -c '$ROCKETMQ_HOME/bin/mqadmin clusterList -n rmqnamesrv:9876' 2>/dev/null | grep -Fq "${mq_settings[1]}"; then
    ready=true
    break
  fi
  sleep 2
done
"$ready" || { echo 'RocketMQ registration timed out' >&2; exit 1; }
for topic in "${mq_settings[2]}" "${mq_settings[3]}"; do
  "${compose[@]}" exec -T rmqbroker sh -c \
    "\$ROCKETMQ_HOME/bin/mqadmin updateTopic -n rmqnamesrv:9876 -c ${mq_settings[0]} -t $topic" >/dev/null
done
"${compose[@]}" ps
