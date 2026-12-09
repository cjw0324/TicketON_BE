#!/usr/bin/env bash
# 로컬 k8s(Docker Desktop)에 전체 스택을 띄운다. 다시 실행하면 바뀐 부분만 반영된다.
#   ./scripts/k8s-up.sh            # 이미지가 이미 있으면 그대로 배포
#   ./scripts/k8s-up.sh --build    # 이미지를 새로 빌드한 뒤 배포
set -euo pipefail
cd "$(dirname "$0")/.."
NS=ticketone

[ "$(kubectl config current-context)" = "docker-desktop" ] || { echo "현재 context가 docker-desktop이 아니다"; exit 1; }
if [ "${1:-}" = "--build" ]; then ./scripts/build-images.sh; BUILT=1; fi

kubectl apply -f k8s/namespace.yaml

# 비밀값은 이미지에 넣지 않고, 로컬 application-secret.yml을 Secret으로 만들어 /app/config에 마운트한다
for m in main-server queue-server; do
  f="service/$m/src/main/resources/application-secret.yml"
  [ -f "$f" ] || { echo "$f 가 없다 (CLAUDE.md의 설정 파일 항목 참고)"; exit 1; }
  kubectl -n "$NS" create secret generic "$m-secret" --from-file=application-secret.yml="$f" \
    --dry-run=client -o yaml | kubectl apply -f -
done

# 인프라 먼저: main-server가 기동하면서 테이블을 만들고, queue-server는 그 스키마를 검증만 한다
kubectl apply -f k8s/postgres.yaml -f k8s/redis.yaml -f k8s/prometheus.yaml
kubectl -n "$NS" rollout status deploy/postgres --timeout=120s
kubectl -n "$NS" rollout status deploy/redis --timeout=120s

# 이미지 태그(:local)가 그대로면 apply만으로는 파드가 바뀌지 않는다. --build 후엔 재시작해 새 이미지를 쓴다
restart_if_built() { [ "${BUILT:-}" = 1 ] && kubectl -n "$NS" rollout restart "$@" || true; }

kubectl apply -f k8s/main-server.yaml
restart_if_built deploy/main-server
kubectl -n "$NS" rollout status deploy/main-server --timeout=180s

kubectl apply -f k8s/queue-server.yaml -f k8s/message-dispatcher.yaml
restart_if_built deploy/queue-server deploy/message-dispatcher
kubectl -n "$NS" rollout status deploy/queue-server --timeout=180s
kubectl -n "$NS" rollout status deploy/message-dispatcher --timeout=180s

kubectl -n "$NS" get pods -o wide
