# 티켓온 (Ticket-On)

인기 공연 예매가 열리는 순간 몰리는 트래픽을 대기열에서 받아내고, 메인 서버가 실제로 감당할 수 있는 만큼만 사용자를 입장시키는 티켓 예매 시스템이다.

| 항목 | 내용 |
|---|---|
| 구성 | 서버 3개 (main, queue, dispatcher) + PostgreSQL + Redis + Prometheus |
| 실행 환경 | 로컬 쿠버네티스 (Docker Desktop), queue-server만 2~5개 자동 확장 |
| 대기열 서버 1개 한계 | 동시 대기자 약 1,700명 (CPU 1코어, p95 500ms 기준, 실측) |
| 입장 속도 | main-server 부하 1~5단계에 따라 초당 200 / 100 / 50 / 20 / 0명 |

---

## 1. 핵심 설계와 이유

| 결정 | 이유 |
|---|---|
| **대기열은 메인 서버를 지키기 위해 존재한다** | 좌석 선점과 결제는 무겁고 늘리기 어렵다. 몰리는 트래픽은 가벼운 대기열이 받고, 메인 서버에는 감당할 수 있는 만큼만 보낸다 |
| **대기열 서버는 무상태, 상태는 모두 Redis** | 순번과 heartbeat가 Redis에 있으니 서버를 몇 개로 늘려도 sticky session이나 인스턴스 간 라우팅이 필요 없다 |
| **SSE 대신 2초 폴링 + heartbeat** | SSE는 대기자 수만큼 소켓을 점유해 500명에서 연결이 거부됐다. 이탈 감지는 30초 heartbeat와 입장 토큰 만료로 충분했다 |
| **입장 인원은 메인 서버의 실제 부하로 결정** | 결제 중인 사람 수(AIMD)는 부하가 아니었다. Prometheus에서 CPU, 힙, P99, DB 커넥션 풀을 읽어 가장 나쁜 지표로 단계를 정한다 |
| **결제는 능동 승인 + Webhook 복구** | 승인 직후 장애가 나도 좌석 정보를 DB(`PurchaseSeat`)에 남겨 두어, 토스 Webhook으로 티켓을 다시 만들거나 환불한다 |
| **인증은 구글 OIDC + 무상태 JWT** | 로그인 경로가 많아 장애 추적이 어려웠다. 폴링마다 Redis 세션을 조회하는 부하를 피하려고 JWT를 유지했다 |
| **queue-server만 수평 확장** | main-server는 로컬 디스크 이미지, 메모리의 알림 연결, 스케줄러 때문에, dispatcher는 승격 중복 때문에 1개로 둔다 |

---

## 2. 시스템 구조


<img width="1501" height="840" alt="system_architecture" src="https://github.com/user-attachments/assets/1afda49e-7538-4724-85fb-fb8ac0154d91" />

<img width="1086" height="500" alt="flow" src="https://github.com/user-attachments/assets/8f128624-22d8-4bcc-983b-6862638ce7ca" />


| 모듈 | 역할 |
|---|---|
| `main-server` (:9000) | 공연, 좌석(Redis 분산 락), 결제·환불, 티켓, 알림, 매니저 기능, 관리자 화면, 이미지 저장, 구글 로그인과 JWT 발급 |
| `queue-server` (:9001) | 대기열 등록과 폴링 응답. JWT 검증만 한다 |
| `message-dispatcher` (:9002) | 메인 서버 부하 단계 판정, 대기열 승격, 입장 토큰 만료 |
| `user` | 인증 라이브러리 (`JwtAuthenticationFilter`, `SecurityConfig`, `AuthUser`) |
| `common` | `JwtConfig`, `CookieUtil` |

서버끼리는 직접 호출하지 않고 Redis로만 상태를 주고받는다. 예외는 queue-server가 입장 슬롯 정보가 없을 때 main-server에 좌석 수를 한 번 묻는 경우뿐이다.

---

## 3. 유저 플로우

### 일반 사용자

```
구글 로그인 → 공연 목록·상세 → [예매하기] → 대기 화면 (내 순번, 2초마다 갱신)
          → 입장 → 좌석 선택 (5분 선점) → 토스 결제 → 티켓 발급 · 알림
```

- 대기 화면을 닫으면 30초 뒤 대기열에서 빠진다
- 입장 후 10분 안에 결제하지 않으면 입장 권한이 만료되고, 그 자리는 다음 대기자에게 돌아간다
- 결제한 티켓은 직접 취소(환불)할 수 있다

### 매니저 (공연 주최자)

```
공연 등록 (포스터, 좌석 배치, 가격, 예매 기간) → 예매 현황 확인 → 환불 처리
```

공연을 등록하는 순간 그 공연의 입장 슬롯(좌석 수)이 Redis에 준비된다.

### 관리자

```
관리자 화면 (/admin) → 대시보드 → 사용자 역할 변경 · 공연 삭제·복구 · 티켓 조회 · 모니터링
```

---

## 4. 시스템 플로우

### 4-1. 대기열에서 입장까지

| 단계 | 담당 | 동작 |
|---|---|---|
| 1. 등록 | queue-server | `POST /api/v1/events/{id}/tickets/waiting` → `ZADD NX WAITING:{id}` (다시 눌러도 순번 유지) |
| 2. 폴링 | queue-server | 같은 경로 `GET`, 2초 주기. 입장 토큰이 있으면 `IN_PROGRESS`, 대기열에 있으면 `IN_ENTRY` + 순번 (heartbeat 갱신), 둘 다 없으면 `EXPIRED` |
| 3. 토큰 회수 | dispatcher (1초) | 발급 후 10분 지난 입장 토큰을 지우고 슬롯을 반환 |
| 4. 단계 판정 | dispatcher (1초) | Prometheus에서 main-server 지표 4개 조회 → 가장 나쁜 지표의 단계 |
| 5. 승격 | dispatcher (1초) | 30초간 폴링 없는 대기자 제거 → 상위 min(단계별 인원, 남은 슬롯)명을 `ENTRY_TOKEN`으로 이동 (Lua 스크립트로 원자 처리) |
| 6. 입장 확인 | main-server | 좌석·결제 API마다 `ENTRY_TOKEN[userId]` 확인 |

### 4-2. 좌석에서 티켓까지

```
좌석 선택 ──────── Redis setIfAbsent 락 (5분 TTL)
   │
/payments/init ─── 선택한 좌석을 PurchaseSeat 테이블에 저장
   │
토스 결제창 ────── 승인
   │
/payments/confirm ─ 토스 승인 API → 티켓 생성 → ENTRY_TOKEN 삭제
   │
   └─ 이 사이에 서버가 죽으면 ── 토스 Webhook(DONE) ── PurchaseSeat로 티켓 재생성
                                                     좌석이 이미 팔렸으면 자동 환불 + 알림
```

### 4-3. 부하 단계와 입장 인원

| 단계 | CPU | 힙 | P99 | DB 풀 | 초당 입장 |
|---|---|---|---|---|---|
| 1 | < 50% | < 60% | < 0.3s | < 50% | 200 |
| 2 | 50~65% | 60~70% | 0.3~0.5s | 50~70% | 100 |
| 3 | 65~80% | 70~80% | 0.5~1s | 70~85% | 50 |
| 4 | 80~90% | 80~90% | 1~2s | 85~95% | 20 |
| 5 | ≥ 90% | ≥ 90% | ≥ 2s | ≥ 95% | 0 |

Prometheus 조회에 실패하면 4단계를 적용한다. 모든 값은 `message-dispatcher`의 `capacity.*` 설정에서 바꿀 수 있다.

### 4-4. 대기열 서버가 늘고 줄 때

| 상황 | 동작 |
|---|---|
| 확장 | CPU가 requests(250m)의 60%를 넘으면 15초마다 최대 2개씩, 최대 5개 |
| 축소 | 5분 동안 지켜본 뒤 1분에 1개씩, 최소 2개 |
| 새 파드 | startupProbe → readiness 통과 후에만 트래픽을 받는다 |
| 종료·재배포 | preStop 10초(Service에서 빠질 시간) → graceful shutdown 20초(처리 중 요청 마무리) |
| 과부하 | 헬스 체크는 관리 포트(9091)로 분리, liveness는 약 1분 무응답일 때만 재시작. 바쁜 파드를 죽이지 않는다 |
| 사용자 영향 | 순번은 Redis에 있어 어느 파드가 받아도 같다. 폴링 몇 번이 실패해도 30초 안이면 대기열에 남는다 |

---

## 5. 트러블슈팅

### [1. 대기열 설계: SSE에서 Polling으로](트러블슈팅_대기열_설계.md)
- **문제**: SSE 대기열이 대기자 수만큼 소켓을 붙잡아 500명에서 연결이 거부됐다
- **해결**: 2초 폴링 + heartbeat(30초) + 입장 토큰 10분 만료로 바꾸고 상태를 Redis로 옮겼다
- **결과**: sticky session과 인스턴스 간 라우팅이 사라져, 서버를 그냥 늘리면 되는 구조가 됐다

### [2. 유량 제어 (1): AIMD 도입](트러블슈팅_유량제어_AIMD.md)
- **문제**: 대기열이 입장 총량만 막고 속도는 막지 않아, 첫 틱에 전원이 메인 서버로 들어갈 수 있었다
- **해결**: 틱당 입장 인원을 AIMD로 조절하고, 슬롯 초기화 경합은 등록 시 초기화 + `HSETNX`로 막았다
- **결과**: 입장 속도를 제어하게 됐지만, 관찰하는 지표의 한계가 다음 개선으로 이어졌다

### [3. 유량 제어 (2): Prometheus 단계 제어](트러블슈팅_유량제어_Prometheus.md)
- **문제**: AIMD가 보던 "결제 중인 사람 수"는 메인 서버의 실제 부하가 아니었다
- **해결**: CPU, 힙, P99, DB 풀을 Prometheus로 읽어 최댓값으로 5단계 판정. 한가할 때 P99가 비어 4단계가 되던 버그도 고쳤다
- **결과**: CPU가 놓치는 DB 풀 포화도 잡고, 부하가 끝나면 다음 수집 주기에 바로 회복한다

### [4. 결제 Webhook 장애 복구](트러블슈팅_결제_Webhook_장애복구.md)
- **문제**: 토스 승인 직후 서버가 죽으면 돈은 빠졌는데 티켓이 발행되지 않았다
- **해결**: 좌석 정보를 `PurchaseSeat`에 영속화하고, Webhook으로 티켓을 재생성하거나 자동 환불한다 (엣지 케이스 4가지)
- **결과**: 승인 이후 어느 지점에서 장애가 나도 돈과 티켓이 어긋나지 않는다

### [5. 인증 구조 단순화](트러블슈팅_인증_구조_단순화.md)
- **문제**: 로그인 방식 4개, 사용자 테이블 2개, 인증 주체 3개가 얽혀 로그인 장애의 원인을 찾기 어려웠다. ID 토큰 검증도 빠져 있었다
- **해결**: 구글 OIDC 하나로 줄이고, Redis 세션과 비교한 뒤 폴링 부하 때문에 무상태 JWT를 유지했다
- **결과**: 인증 경로가 하나가 되고, ID 토큰 서명·발급자·nonce 검증을 Spring Security가 맡는다

### [6. 저장소 전환](트러블슈팅_저장소_전환.md)
- **문제**: MySQL에서 PostgreSQL로 옮기자 `@Lob`이 객체 참조(`oid`)가 되는 등 MySQL에서만 맞던 동작 4가지가 드러났다
- **해결**: 컬럼을 `text`로 바꾸고, 이미지는 S3 대신 로컬 디스크에 저장하며 형식을 확장자가 아니라 파일 시그니처로 판별한다
- **결과**: 외부 계정 없이 개발, 테스트, CI가 같은 PostgreSQL 16에서 돈다

### [7. 쿠버네티스 자동 확장과 과부하 연쇄 재시작](트러블슈팅_k8s_자동확장.md)
- **문제**: 파드 하나의 한계를 재다가, 한계를 넘자 liveness 실패로 4번 재시작되며 처리량이 초당 810건에서 210건으로 무너지는 것을 발견했다
- **해결**: 헬스 체크를 관리 포트(9091)로 분리하고 liveness를 1초 × 3회에서 5초 × 6회로 바꿨다
- **결과**: 한계를 넘어도 재시작 0회, 실패율 0%로 초당 약 880건을 유지한다. 파드 1개 한계는 동시 대기자 약 1,700명

---

## 6. 이전 버전에서 바뀐 것

| 영역 | 이전 | 현재 | 이유 |
|---|---|---|---|
| 대기열 통신 | SSE (연결 유지, 서버 push) | Short Polling + heartbeat | 대기자 수만큼 소켓을 점유해 500명에서 연결 거부. 상태를 Redis로 옮겨 sticky session과 Stream 라우팅 제거 |
| 입장 인원 결정 | AIMD (`HLEN ENTRY_TOKEN` 기준) | Prometheus 지표 5단계 | 결제 중인 사람 수는 메인 서버의 실제 부하가 아니었다 |
| 입장 토큰 | 만료 없음 | 발급 10분 후 만료 + 슬롯 반환 | 결제하지 않고 떠난 사용자가 슬롯을 영구 점유 |
| 인증 | 이메일·구글·카카오, 리프레시 토큰, 블랙리스트 | 구글 OIDC + JWT 1일 | 경로가 많아 장애 추적이 어려웠고 ID 토큰 검증이 빠져 있었다. 폴링 경로의 Redis 부하를 고려해 세션 대신 JWT 유지 |
| DB | MySQL | PostgreSQL 16 | 로컬·테스트·CI·배포를 같은 엔진으로 통일 |
| 이미지 | S3 Presigned URL | main-server 로컬 디스크 | 외부 계정 없이 실행. 형식은 파일 시그니처로 판별 |
| 배포 이미지 | 서버별 Dockerfile, 빌드 시 `application-secret.yml`이 이미지에 포함 | 공유 Dockerfile 1개, 비밀값은 k8s Secret으로 마운트 | 이미지에 접근할 수 있으면 비밀값도 꺼낼 수 있었다 |
| 대기열 서버 수 | 1개 | 쿠버네티스 HPA로 2~5개 자동 확장 | 예매 오픈 순간의 폴링 트래픽을 파드 수로 받는다 |
| CI | 모듈별 workflow 4개 + AWS 배포, GitHub Secret 필요 | 단일 `./gradlew build`, 테스트는 더미 값, Claude Code PR 리뷰 | 포크한 저장소에 Secret이 없어 CI가 항상 실패. 테스트가 실제 키를 알 이유가 없었다 |

---

## 7. 실행

각 서버의 `application-secret.yml`(gitignore)에 JWT 비밀키, DB 계정, 구글 OIDC 클라이언트, 토스 시크릿 키가 필요하다.

**로컬 쿠버네티스 (Docker Desktop, Kubernetes 1.30 이상)**

```bash
./scripts/k8s-up.sh --build          # 이미지 3개 빌드 → Secret 생성 → PostgreSQL·Redis·Prometheus → 서버 순서로 배포
./scripts/k8s-up.sh                  # 이미지 변경 없이 매니페스트만 반영 (반복 실행 가능)
./scripts/k8s-down.sh                # 네임스페이스 삭제 (DB 데이터 포함)
```

**Gradle로 직접 실행**

```bash
docker compose up -d                 # PostgreSQL 5432, Redis 6379, Prometheus 9090
./gradlew :main-server:bootRun       # 스키마 생성을 위해 먼저 실행
./gradlew :queue-server:bootRun
./gradlew :message-dispatcher:bootRun
```

두 방식은 포트가 겹치지 않지만 메모리를 함께 쓰므로 하나만 띄우는 것을 권장한다.

---

## 8. 기술 스택

| 분류 | 사용 기술 |
|---|---|
| 언어·프레임워크 | Java 21, Spring Boot 3.4, Spring Security (OAuth2 Client), Spring Data JPA, QueryDSL |
| 저장소 | PostgreSQL 16, Redis 7 (ZSet, Hash, Lua 스크립트) |
| 모니터링 | Micrometer, Prometheus |
| 결제 | 토스페이먼츠 |
| 테스트 | JUnit 5, Mockito, Testcontainers, k6 |
| 인프라 | Docker, Kubernetes (Docker Desktop, HPA, metrics-server), GitHub Actions, Claude Code PR 리뷰 |

## 문서

- [기능 명세서](docs/기능_명세서.md)
- [API 명세서](docs/API%20명세서..md)
- [ERD](docs/티켓팅%20ERD%20v2.png)
