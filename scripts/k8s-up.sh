#!/usr/bin/env bash
# 로컬 k8s(Docker Desktop, Kubernetes 1.30 이상: preStop sleep 사용)에 전체 스택을 띄운다. 다시 실행하면 바뀐 부분만 반영된다.
#   ./scripts/k8s-up.sh            # 이미지가 이미 있으면 그대로 배포
#   ./scripts/k8s-up.sh --build    # 이미지를 새로 빌드한 뒤 배포
set -euo pipefail
cd "$(dirname "$0")/.."
NS=ticketone

[ "$(kubectl config current-context)" = "docker-desktop" ] || { echo "현재 context가 docker-desktop이 아니다"; exit 1; }
if [ "${1:-}" = "--build" ]; then ./scripts/build-images.sh; BUILT=1; fi

kubectl apply -f k8s/namespace.yaml

# HPA가 CPU 사용량을 읽으려면 metrics-server가 필요하다. Docker Desktop kubelet 인증서는 자체 서명이라 TLS 검증을 끈다
METRICS_SERVER=https://github.com/kubernetes-sigs/metrics-server/releases/download/v0.9.1/components.yaml
# 이미 있으면 건드리지 않는다 (다시 apply하면 아래 패치가 지워져 매번 재시작된다)
if ! kubectl -n kube-system get deploy metrics-server >/dev/null 2>&1; then
  kubectl apply -f "$METRICS_SERVER" >/dev/null
  kubectl -n kube-system patch deploy metrics-server --type=json \
    -p '[{"op":"add","path":"/spec/template/spec/containers/0/args/-","value":"--kubelet-insecure-tls"}]'
  kubectl -n kube-system rollout status deploy/metrics-server --timeout=120s
fi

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

# HPA를 먼저 적용한다. queue-server 매니페스트에는 replicas가 없어 파드 수는 HPA(2~5)가 정한다
kubectl apply -f k8s/hpa.yaml -f k8s/queue-server-pdb.yaml
kubectl apply -f k8s/queue-server.yaml -f k8s/message-dispatcher.yaml
restart_if_built deploy/queue-server deploy/message-dispatcher
kubectl -n "$NS" rollout status deploy/queue-server --timeout=180s
kubectl -n "$NS" rollout status deploy/message-dispatcher --timeout=180s

kubectl -n "$NS" get pods -o wide
