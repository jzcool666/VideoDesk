#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
compose=(docker compose -p videodesk --env-file .env -f docker-compose.yml -f compose.local-storage.yml)
"${compose[@]}" config --quiet
"${compose[@]}" run --rm --no-deps --user root --entrypoint sh rmqbroker -c \
  'mkdir -p /home/rocketmq/store /home/rocketmq/logs && chown -R 3000:3000 /home/rocketmq/store /home/rocketmq/logs'
"${compose[@]}" up --wait --wait-timeout 180
ready=false
for attempt in $(seq 1 30); do
  if "${compose[@]}" exec -T rmqbroker sh -c '$ROCKETMQ_HOME/bin/mqadmin clusterList -n rmqnamesrv:9876' 2>/dev/null | grep -q broker-a; then
    ready=true
    break
  fi
  sleep 2
done
"$ready" || { echo 'RocketMQ registration timed out' >&2; exit 1; }
for topic in video-analysis-topic video-analysis-dead-topic; do
  "${compose[@]}" exec -T rmqbroker sh -c \
    "\$ROCKETMQ_HOME/bin/mqadmin updateTopic -n rmqnamesrv:9876 -c DefaultCluster -t $topic" >/dev/null
done
"${compose[@]}" ps
