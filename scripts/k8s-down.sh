#!/usr/bin/env bash
# 로컬 k8s 스택을 내린다. 네임스페이스를 지우므로 PostgreSQL 데이터와 업로드 이미지(PVC)도 함께 삭제된다
set -euo pipefail
[ "$(kubectl config current-context)" = "docker-desktop" ] || { echo "현재 context가 docker-desktop이 아니다"; exit 1; }
kubectl delete namespace ticketone --ignore-not-found --wait=true
