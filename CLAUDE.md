# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Run Commands

루트의 `./gradlew`로 모든 모듈을 빌드하거나, 모듈별로 개별 실행할 수 있다.

```bash
# 전체 빌드
./gradlew build

# 특정 모듈 빌드
./gradlew :main-server:build
./gradlew :queue-server:build
./gradlew :message-dispatcher:build

# 특정 모듈 실행
./gradlew :main-server:bootRun
./gradlew :queue-server:bootRun
./gradlew :message-dispatcher:bootRun

# 전체 테스트
./gradlew test

# 특정 모듈 테스트
./gradlew :main-server:test

# 단일 테스트 클래스 실행
./gradlew :main-server:test --tests "org.codeNbug.mainserver.domain.seat.controller.SeatControllerTest"
```

**로컬 인프라 (PostgreSQL 16 + Redis 7 + Prometheus, Docker):**
```bash
docker compose up -d   # PostgreSQL localhost:5432 (ticketone / ticketon / ticketon), Redis localhost:6379, Prometheus localhost:9090
```
`DB_URL`, `DB_USERNAME`, `DB_PASSWORD` 환경 변수로 덮어쓸 수 있다. 스키마는 main-server가 `ddl-auto: update`로 만들고 queue-server는 `validate`만 하므로 main-server를 먼저 띄운다.

**서버 포트:**
- main-server: `9000`
- queue-server: `9001`
- message-dispatcher: `9002`

## 프로젝트 구조 (멀티 모듈)

```
service/
├── main-server/       # 핵심 비즈니스 (이벤트/좌석/결제/알림)
├── queue-server/      # 대기열 등록/폴링 (Redis ZSet + Hash)
├── message-dispatcher/# 메인 서버 부하 판정(Prometheus) + 대기열 승격 스케줄러
├── user/              # 인증/인가 라이브러리 (bootJar 비활성)
└── common/            # JwtConfig(발급/검증), CookieUtil
```

**의존 관계:**
- `main-server` → `user`, `common`
- `queue-server` → `user`, `common`
- `user` → `common`
- `message-dispatcher` → 독립 (Redis, Prometheus만 사용)

`user` 모듈은 라이브러리로만 동작 (`bootJar` disabled). `AuthUser`, `JwtAuthenticationFilter`, `SecurityConfig` 등 인증 인프라를 main-server와 queue-server가 공유한다.

## 인증 (구글 OIDC만 사용)

자체 회원가입/비밀번호/카카오/리프레시 토큰은 없다. 로그인은 구글 OIDC 하나다.

1. 프론트 `/auth`의 버튼 → `GET /oauth2/authorization/google` (Spring Security `oauth2Login`, scope `openid profile email`)
2. 구글 → `https://localhost:3001/auth/google/callback` (Vite가 main-server로 프록시). Spring Security가 code 교환과 ID 토큰 검증(서명, iss, aud, exp, nonce)을 한다
3. `GoogleLoginHandler`: `google_sub`로 사용자 조회/생성(이메일 미인증 계정 거부) → 자체 JWT(HS256, sub=userId, claim role, 1일)를 HttpOnly `accessToken` 쿠키로 발급 → 프론트 `/auth/callback`
4. 이후 요청은 `JwtAuthenticationFilter`가 쿠키(또는 Bearer)를 검증해 `AuthUser(userId, role)`를 넣는다. DB 조회 없음. 현재 사용자 id는 `SecurityUtil.getCurrentUserId()`
5. 로그아웃: `POST /api/v1/users/logout` (쿠키 삭제). 만료 시 다시 로그인

- 역할(USER/MANAGER/ADMIN)은 `users.role`. 관리자 화면(`/admin/users`)이나 DB에서 바꾸며, 바뀐 역할은 다시 로그인해야 토큰에 반영된다
- 관리자 화면(Thymeleaf, `:9000/admin`)도 같은 쿠키를 쓴다 (localhost 쿠키는 포트와 무관하게 공유)
- Google Cloud에 등록할 값(로컬): JavaScript 원본 `https://localhost:3001`, 리디렉션 URI `https://localhost:3001/auth/google/callback`

## 대기열 시스템 아키텍처

전체 대기열 흐름의 핵심이므로 반드시 이해해야 한다. 상태는 모두 Redis에만 있다 (queue-server는 무상태, sticky session 불필요).

### Redis 키 구조 (값은 모두 평문 문자열)

| 키 | 타입 | 용도 |
|----|------|------|
| `WAITING:{eventId}` | ZSet | 대기열. member = userId, score = 등록 순번 |
| `WAITING_HEARTBEAT:{eventId}` | ZSet | member = userId, score = 마지막 폴링 시각(ms) |
| `WAITING_QUEUE_IDX` | Hash | eventId별 자동 증가 순번 |
| `ENTRY_QUEUE_COUNT` | Hash | eventId별 남은 입장 슬롯 (이벤트 등록 시 main-server가 좌석 수로 초기화) |
| `ENTRY_TOKEN` | Hash | 승격된 사용자. userId → eventId |
| `ENTRY_TOKEN_ISSUED` | ZSet | member = userId, score = 토큰 발급 시각(ms) — 만료 처리용 |

### 흐름 (Polling)

1. **등록**: `POST /api/v1/events/{id}/tickets/waiting` → queue-server가 `ZADD NX WAITING:{id}` (재요청 시 순번 유지)
2. **폴링**: `GET /api/v1/events/{id}/tickets/waiting` (클라이언트 2초 주기)
   - `ENTRY_TOKEN[userId] == eventId` → `IN_PROGRESS` (메인 서버로 입장)
   - ZSet에 있음 → `IN_ENTRY` + `order`(순번), heartbeat 갱신
   - 둘 다 없음 → `EXPIRED`
3. **승격 (매 1초)**: message-dispatcher `EntryPromoteThread`
   - `expire_entry_tokens.lua`: 발급 후 `queue.entry-token-ttl`(10분) 지난 토큰 삭제 + 슬롯 반환 (결제 완료로 이미 삭제된 토큰은 반환 안 함)
   - `MainServerCapacityMonitor`로 main-server 부하 단계(1~5) 판정 → 단계별 인원을 활성 이벤트 수로 나눔
   - `promote_waiting.lua`: `queue.heartbeat-timeout`(30초) 동안 폴링 없는 대기자 제거 → 상위 min(인원, 남은 슬롯)명을 ZSet에서 `ENTRY_TOKEN`으로 이동
4. **인증**: main-server 좌석/결제 API의 `EntryTokenValidator.validate(userId)`가 `ENTRY_TOKEN[userId]` 존재 확인
5. **해제**: 결제 완료 후 `RedisLockService.releaseAllEntryQueueLocks(userId)`가 `ENTRY_TOKEN[userId]` 삭제

### 메인 서버 처리 여력 판정 (Prometheus)

message-dispatcher가 Prometheus HTTP API(`/api/v1/query`)로 main-server 지표를 매 틱 조회한다 (`capacity.*` 설정).

- 지표: CPU(`process_cpu_usage`), 힙 사용률, API P99(`http_server_requests_seconds_bucket`), Hikari 활성/최대 커넥션
- 지표마다 경계값 4개로 1~5단계, **가장 나쁜 지표의 단계**가 전체 단계
- 단계별 틱당 승격 인원: `capacity.batch-sizes` (기본 200/100/50/20/0, 5단계는 입장 중단)
- Prometheus 조회 실패 시 `capacity.fallback-level`(기본 4) 적용
- 현재 단계는 dispatcher의 `queue_main_server_load_level` 게이지로 노출
- Prometheus: 로컬은 `docker-compose.yml` + `prometheus/prometheus.yml`(호스트의 main-server를 `host.docker.internal:9000`으로 수집), k8s는 `k8s/prometheus.yaml`. 둘 다 scrape 5초, job=`main-server`. 판정 지연은 최대 scrape 주기만큼
- P99 쿼리는 `or vector(0)`로 끝난다. 요청이 없으면 히스토그램 시계열이 없어 결과가 비는데, 이를 조회 실패(fallback 4단계)로 보지 않기 위해서다. 다른 지표는 결과가 비면 서버 다운으로 보고 fallback을 적용한다
- 경계값/인원은 부하 테스트로 조정한다

message-dispatcher는 반드시 단일 인스턴스로 실행한다 (승격 중복 방지).

## 결제 흐름

좌석 선택(Redis 분산 락) → 결제 사전 등록(`/payments/init`) → 토스페이먼츠 승인(`/payments/confirm`) → 티켓 생성 → `ENTRY_TOKEN` 삭제

좌석 선택 시 `seat:lock:{userId}:{eventId}:{seatId}` 키로 Redis `setIfAbsent` 락을 걸고, 5분 TTL 후 자동 해제된다.

### 결제 장애 복구 (Webhook 보조 경로)

`/payments/confirm`(능동 승인) 도중 장애가 발생해도 Toss Webhook(`DONE`)이 도착하면 자동 복구된다.

**복구 전제 조건**: `/payments/init` 시점에 선택된 좌석 ID를 `PurchaseSeat` 테이블에 영속화해 Redis 락 소실 이후에도 좌석 정보를 DB에서 조회할 수 있다.

| 장애 시나리오 | 감지 조건 | 처리 |
|---|---|---|
| EC1: 중복 Webhook 동시 수신 | `SELECT FOR UPDATE` 비관적 락 | 두 번째 요청은 락 대기 후 멱등성 체크로 즉시 return |
| EC2: 티켓 생성 후 상태 미갱신 | `tickets` 존재 + `status != DONE` | `setPaymentStatus(DONE)` 복구 |
| EC3: 좌석이 타인에게 이미 점유 | `PurchaseSeat` 존재 + `seat.available=false` | Toss 자동 환불 + 사용자 알림 |
| EC4: 티켓·좌석 모두 미생성 | `PurchaseSeat` 존재 + 좌석 사용 가능 | 좌석 예약 + 티켓 재생성 후 DONE |

`handleWebhook()`은 `@Transactional` + `findByPaymentUuidWithLock()`(`SELECT FOR UPDATE`)으로 동시성을 보장한다.

## 이미지 업로드 (로컬 저장)

S3를 쓰지 않고 main-server 디스크에 저장한다.

- 업로드: `POST /api/v1/images` (multipart `file`, MANAGER/ADMIN, 5MB 이하) → `{ url }`
- 조회: `GET /api/v1/images/{uuid}.{ext}` (공개, `ImageResourceConfig`가 정적 리소스로 제공, 1년 캐시)
- 형식은 파일 시그니처로 판별(JPG/PNG/WEBP/GIF/AVIF만 허용. HEIC와 SVG는 거부)하고 파일명은 UUID로 새로 만든다 — 클라이언트 파일명/확장자는 믿지 않는다
- `storage.local.dir` (기본 `./uploads`, prod/k8s `/app/uploads` PVC), `storage.local.public-base-url` (반환 URL 앞부분. 로컬 기본값 `https://localhost:3001`은 Vite 프록시 경유)
- 저장소가 파드 로컬 볼륨(RWO)이라 main-server를 여러 대로 늘리면 공유 스토리지가 필요하다

## 로컬 쿠버네티스 (Docker Desktop)

- 이미지: 루트 `Dockerfile` 하나를 `--build-arg MODULE=<모듈>`로 공유한다. `scripts/build-images.sh`가 `main-server:local` 등 3개를 만든다 (`imagePullPolicy: Never`)
- 비밀값은 이미지에 넣지 않는다 (`.dockerignore`). `scripts/k8s-up.sh`가 로컬 `application-secret.yml`로 `<모듈>-secret`을 만들고 `/app/config`에 마운트한다 (Spring Boot 기본 설정 위치)
- 실행 프로필은 `prod`. 서비스 주소(`redis`, `postgres`, `main-server`)와 쿠키 도메인 등은 매니페스트의 환경 변수로 덮어쓴다
- `k8s-up.sh`는 반복 실행해도 된다. `--build`를 주면 이미지를 다시 만들고 파드를 재시작한다. `k8s-down.sh`는 네임스페이스째 지운다 (DB 데이터 포함)
- main-server, message-dispatcher는 replicas 1 + `Recreate`. 늘릴 수 있는 것은 queue-server뿐이다
- Redis는 볼륨 없이 뜬다. Redis 파드가 재시작되면 대기열과 입장 토큰이 사라지고, `ENTRY_QUEUE_COUNT`는 다음 대기열 등록 때 queue-server가 main-server의 **전체 좌석 수**로 다시 채운다 (이미 팔린 좌석을 빼지 않아 슬롯이 실제보다 많아질 수 있다)
- queue-server 자동 확장: `k8s/hpa.yaml` (2~5개, CPU requests 250m 대비 60%, 축소는 5분 안정화 후 1분에 1개). `k8s-up.sh`가 metrics-server(v0.9.1, `--kubelet-insecure-tls`)를 없을 때만 설치한다
  - `queue-server.yaml`에는 `replicas`를 적지 않는다. 적으면 apply할 때마다 HPA가 정한 파드 수를 덮어쓴다
  - 종료 순서: preStop 10초(엔드포인트에서 빠지는 시간) → SIGTERM → graceful shutdown 최대 20초. `terminationGracePeriodSeconds: 40`은 이 합보다 커야 한다
  - startupProbe가 기동 완료 전까지 liveness/readiness를 미룬다 (main-server도 동일, 첫 기동의 테이블 생성 대비)
  - PDB `minAvailable: 1`
  - 헬스 체크는 관리 포트 9091(`management.server.port`)로 분리했다. 같은 포트면 과부하 때 probe가 사용자 요청 뒤에 줄 서서 liveness 실패 → 연쇄 재시작이 난다. liveness는 5초 × 6회로 느슨하게 둔다 (`트러블슈팅_k8s_자동확장.md`)
  - 파드 1개(CPU 1코어) 한계: 동시 대기자 약 1,700명 (폴링 초당 850건, p95 500ms 기준)
- `k8s/ingress.yaml`은 아직 `k8s-up.sh`가 적용하지 않는다 (Gateway API 전환은 다음 단계)

## 문서

설계 변경 이력과 이유는 루트의 `트러블슈팅_*.md`에 있다. 구조를 바꾸면 해당 문서와 README의 "이전 버전에서 바뀐 것" 표를 함께 갱신한다.

## 설정 파일

민감한 값은 `application-secret.yml`에 저장하며 gitignore 처리되어 있다. `application.yml`에서 `ON_SECRET`으로 표시된 값들이 해당된다. (JWT secret, Toss API 키, 구글 OIDC 클라이언트 ID/Secret `spring.security.oauth2.client.registration.google.*`)

## 테스트

- **단위/슬라이스 테스트**: MockMvc + Mockito 사용
- **통합 테스트**: Testcontainers (PostgreSQL + Redis) 사용 — **Docker 실행 필요**
- 통합 테스트 프로파일(`application-test.yml`)은 `ddl-auto: create`로 테이블을 새로 생성한다.

## QueryDSL

`user`와 `main-server`에서 QueryDSL을 사용한다. Q클래스는 `build/generated/querydsl`에 APT로 생성되며, `./gradlew compileJava` 실행 후 IDE에서 인식된다.
