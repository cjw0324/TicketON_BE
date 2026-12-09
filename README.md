# 티켓온 (Ticket-On)

대기열로 트래픽을 받아내고, 메인 서버의 처리 여력만큼만 사용자를 입장시키는 티켓 예매 시스템이다.

## 1. 핵심 설계

- **대기열은 메인 서버를 보호하기 위해 존재한다.** 대기열 서버 자신은 무상태로 두고, 상태는 모두 Redis에 둔다.
- **입장 인원은 메인 서버의 실제 부하로 정한다.** Prometheus에서 CPU, 힙, API P99, DB 커넥션 풀을 읽어 1~5단계로 판정하고, 단계별로 초당 입장 인원을 정한다.
- **결제는 돈과 티켓이 어긋나지 않게 한다.** 능동 승인을 기본으로 하고, 승인 도중 장애가 나면 토스 Webhook이 복구한다.
- **인증은 구글 OIDC 하나와 무상태 JWT로 단순하게 유지한다.**

## 2. 시스템 구성

```
                       ┌──────────── queue-server (:9001, 수평 확장) ─────────────┐
브라우저 ── 2초 폴링 ──▶│ 등록: ZADD NX WAITING:{id}                                │
                       │ 폴링: ENTRY_TOKEN 확인 → 순번 응답 → heartbeat 갱신         │
                       └──────────────────────────┬──────────────────────────────┘
                                                  │
                                               Redis ◀──── message-dispatcher (:9002, 단일)
                                                  │          매 1초: 토큰 만료 → 부하 단계 판정
                                                  │          → 단계별 인원만큼 ZSet → ENTRY_TOKEN
                                                  │                    │
브라우저 ── 좌석·결제 ──▶ main-server (:9000) ──────┘          Prometheus (:9090)
                         ENTRY_TOKEN 검증                    ◀── main-server 지표 5초 수집
                         PostgreSQL, 토스페이먼츠
```

| 모듈 | 역할 |
|---|---|
| `main-server` | 공연, 좌석(Redis 분산 락), 결제·환불, 티켓, 알림, 매니저 기능, 관리자 화면, 이미지 저장, 구글 로그인과 JWT 발급 |
| `queue-server` | 대기열 등록과 폴링 응답. JWT 검증만 한다 |
| `message-dispatcher` | 메인 서버 부하 단계 판정, 대기열 승격, 입장 토큰 만료 |
| `user` | 인증 라이브러리 (`JwtAuthenticationFilter`, `SecurityConfig`, `AuthUser`) |
| `common` | `JwtConfig`, `CookieUtil` |

서버끼리 직접 호출하지 않고 Redis로만 상태를 주고받는다. 예외는 queue-server가 입장 슬롯 정보가 없을 때 main-server에 좌석 수를 한 번 묻는 경우뿐이다.

## 3. 예매 흐름

1. **대기열 등록**: `POST /api/v1/events/{id}/tickets/waiting` → `WAITING:{id}` ZSet에 순번 등록 (재요청 시 순번 유지)
2. **폴링**: `GET` 같은 경로, 2초 주기. `IN_ENTRY` + 순번 / `IN_PROGRESS`(입장) / `EXPIRED`
3. **승격**: dispatcher가 매초 30초간 폴링 없는 대기자를 지우고, 상위 N명을 `ENTRY_TOKEN` Hash로 옮긴다
4. **좌석 선택**: main-server가 `ENTRY_TOKEN`을 확인하고 좌석을 Redis 락으로 5분간 잡는다
5. **결제**: `/payments/init`(좌석을 `PurchaseSeat`에 영속화) → 토스 승인 → `/payments/confirm` → 티켓 생성 → `ENTRY_TOKEN` 삭제
6. **미결제 이탈**: 입장 후 10분 안에 결제하지 않으면 토큰이 만료되고 슬롯이 반환된다

## 4. 부하 단계와 입장 인원

| 단계 | CPU | 힙 | P99 | DB 풀 | 초당 입장 |
|---|---|---|---|---|---|
| 1 | < 50% | < 60% | < 0.3s | < 50% | 200 |
| 2 | 50~65% | 60~70% | 0.3~0.5s | 50~70% | 100 |
| 3 | 65~80% | 70~80% | 0.5~1s | 70~85% | 50 |
| 4 | 80~90% | 80~90% | 1~2s | 85~95% | 20 |
| 5 | ≥ 90% | ≥ 90% | ≥ 2s | ≥ 95% | 0 |

최종 단계는 네 지표 중 가장 나쁜 단계다. Prometheus 조회에 실패하면 4단계를 적용한다. 모든 값은 `message-dispatcher`의 `capacity.*` 설정에서 바꿀 수 있다.

## 5. 이전 버전에서 바뀐 것

| 영역 | 이전 | 현재 | 이유 |
|---|---|---|---|
| 대기열 통신 | SSE (연결 유지, 서버 push) | Short Polling + heartbeat | 대기자 수만큼 소켓을 점유해 500명에서 연결 거부. 상태를 Redis로 옮겨 sticky session과 Stream 라우팅 제거 |
| 입장 인원 결정 | AIMD (`HLEN ENTRY_TOKEN` 기준) | Prometheus 지표 5단계 | 결제 중인 사람 수는 메인 서버의 실제 부하가 아니었다 |
| 입장 토큰 | 만료 없음 | 발급 10분 후 만료 + 슬롯 반환 | 결제하지 않고 떠난 사용자가 슬롯을 영구 점유 |
| 인증 | 이메일·구글·카카오, 리프레시 토큰, 블랙리스트 | 구글 OIDC + JWT 1일 | 경로가 많아 장애 추적이 어려웠고 ID 토큰 검증이 빠져 있었다. 폴링 경로의 Redis 부하를 고려해 세션 대신 JWT 유지 |
| DB | MySQL | PostgreSQL 16 (Docker) | 로컬·테스트·CI·배포를 같은 엔진으로 통일 |
| 이미지 | S3 Presigned URL | main-server 로컬 디스크 | 외부 계정 없이 실행. 형식은 파일 시그니처로 판별 |
| 배포 이미지 | 서버별 Dockerfile, 빌드 시 `application-secret.yml`이 이미지에 포함 | 공유 Dockerfile 1개, 비밀값은 k8s Secret으로 마운트 | 이미지에 접근할 수 있으면 비밀값도 꺼낼 수 있었다 |
| CI | 모듈별 workflow 4개 + AWS 배포, GitHub Secret 필요 | 단일 `./gradlew build`, 테스트는 더미 값 | 포크한 저장소에 Secret이 없어 CI가 항상 실패. 테스트가 실제 키를 알 이유가 없었다 |

## 6. 트러블슈팅

| 문서 | 내용 |
|---|---|
| [대기열 설계: SSE에서 Polling으로](트러블슈팅_대기열_설계.md) | SSE 장애 원인(스레드가 아니라 소켓), "폴링은 이탈 감지가 안 된다"는 이전 결론을 뒤집은 과정, heartbeat와 토큰 만료, `ZRANGE 0 -1` 경계값 버그 |
| [유량 제어 (1): AIMD 도입](트러블슈팅_유량제어_AIMD.md) | 총량만 막고 속도는 막지 못하던 문제, AIMD 도입, 슬롯 초기화 경합 조건 |
| [유량 제어 (2): Prometheus 단계 제어](트러블슈팅_유량제어_Prometheus.md) | AIMD 지표의 한계, 수집 경로 비교, 최댓값 판정과 fallback 단계, 빈 P99 결과로 한가할 때 4단계가 되던 버그, 부하 테스트 결과 |
| [결제 Webhook 장애 복구](트러블슈팅_결제_Webhook_장애복구.md) | 승인 후 장애 시 티켓 미발행, `PurchaseSeat` 영속화, 엣지 케이스 4가지, 취소 상태 미반영 버그 |
| [인증 구조 단순화](트러블슈팅_인증_구조_단순화.md) | 인증 경로 정리, 구글 OIDC 전환, JWT와 Redis 세션 비교 |
| [저장소 전환](트러블슈팅_저장소_전환.md) | PostgreSQL 전환 시 `@Lob`·대소문자 검색 문제, 로컬 이미지 저장과 파일 시그니처 판별, AVIF 업로드 사례 |

## 7. 로컬 실행

```bash
docker compose up -d                 # PostgreSQL 5432, Redis 6379, Prometheus 9090
./gradlew :main-server:bootRun       # 스키마 생성을 위해 먼저 실행
./gradlew :queue-server:bootRun
./gradlew :message-dispatcher:bootRun
```

각 서버의 `application-secret.yml`(gitignore)에 JWT 비밀키, DB 계정, 구글 OIDC 클라이언트, 토스 시크릿 키가 필요하다.

로컬 쿠버네티스(Docker Desktop)에 띄우려면:

```bash
./scripts/k8s-up.sh --build          # 이미지 3개 빌드 → Secret 생성 → PostgreSQL·Redis·Prometheus → 서버 순서로 배포
./scripts/k8s-up.sh                  # 이미지 변경 없이 매니페스트만 반영 (반복 실행 가능)
./scripts/k8s-down.sh                # 네임스페이스 삭제 (DB 데이터 포함)
```

Docker Compose 인프라와 포트가 겹치지는 않지만 메모리를 함께 쓰므로 `docker compose stop` 후 실행하는 것을 권장한다.

## 8. 기술 스택

| 분류 | 사용 기술 |
|---|---|
| 언어·프레임워크 | Java 21, Spring Boot 3.4, Spring Security (OAuth2 Client), Spring Data JPA, QueryDSL |
| 저장소 | PostgreSQL 16, Redis 7 (ZSet, Hash, Lua 스크립트) |
| 모니터링 | Micrometer, Prometheus |
| 결제 | 토스페이먼츠 |
| 테스트 | JUnit 5, Mockito, Testcontainers, k6 |
| 인프라 | Docker Compose, Kubernetes (Docker Desktop), GitHub Actions, Claude Code PR 리뷰 |

## 문서

- [기능 명세서](docs/기능_명세서.md)
- [API 명세서](docs/API%20명세서..md)
- [ERD](docs/티켓팅%20ERD%20v2.png)
