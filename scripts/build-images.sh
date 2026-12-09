#!/usr/bin/env bash
# 서버 이미지 3개를 로컬 태그(:local)로 빌드한다. Docker Desktop k8s는 로컬 이미지를 그대로 쓴다 (imagePullPolicy: Never)
#   ./scripts/build-images.sh                 # 전부
#   ./scripts/build-images.sh queue-server    # 일부만
set -euo pipefail
cd "$(dirname "$0")/.."

modules=("$@")
[ ${#modules[@]} -eq 0 ] && modules=(main-server queue-server message-dispatcher)

for m in "${modules[@]}"; do
  echo "==> ${m}:local"
  docker build --build-arg MODULE="$m" -t "${m}:local" .
done
