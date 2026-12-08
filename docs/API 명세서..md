# REST API 명세서

## 1. 사용자 관련 API

### 인증 방식

- 로그인은 구글 OIDC 하나다. 이메일 회원가입, 이메일 인증, 카카오 로그인, 리프레시 토큰, 회원탈퇴 API는 삭제했다.
- 로그인에 성공하면 main-server가 자체 JWT(HS256, `sub` = userId, `role` 클레임, 만료 1일)를 `accessToken` 쿠키(HttpOnly, SameSite=Lax)로 발급한다.
- 이후 요청은 쿠키 또는 `Authorization: Bearer` 헤더로 인증한다. main-server와 queue-server가 같은 방식으로 검증한다.
- 토큰이 없거나 만료되면 보호된 API는 401을 응답한다. 다시 구글 로그인을 하면 된다.
- 역할(`ROLE_USER`, `ROLE_MANAGER`, `ROLE_ADMIN`)은 관리자 화면에서 바꾸며, 다시 로그인해야 토큰에 반영된다.

### **구글 로그인 시작 (GET /oauth2/authorization/google)**

- **설명**: 구글 로그인 페이지로 302 이동한다. Spring Security가 state와 nonce를 만들어 로그인 왕복 동안만 보관한다.
- **인증**: 아니오

### **구글 로그인 콜백 (GET /auth/google/callback)**

- **설명**: 구글이 돌려보내는 주소다. Spring Security가 code를 ID 토큰으로 교환하고 서명, iss, aud, exp, nonce를 검증한 뒤 `GoogleLoginHandler`가 처리한다.
  - 이메일 미인증 구글 계정이면 거부한다.
  - `google_sub`로 사용자를 조회하고, 없으면 `ROLE_USER`로 가입시킨다.
  - JWT를 `accessToken` 쿠키로 발급한다.
- **응답**:
  - 성공: 302 `{프론트 주소}/auth/callback` (Set-Cookie: accessToken)
  - 실패: 302 `{프론트 주소}/auth?error=login_failed`
  - 이메일 미인증: 302 `{프론트 주소}/auth?error=email_not_verified`
- **인증**: 아니오

### **로그아웃 (POST /api/v1/users/logout)**

- **설명**: `accessToken` 쿠키를 삭제한다. 서버에 토큰 상태를 저장하지 않으므로, 쿠키 밖으로 복사된 토큰은 만료 시각까지 유효하다.
- **응답 예시 (성공)**:

    ```json
    {
      "code": "200-SUCCESS",
      "msg": "로그아웃 성공",
      "data": null
    }
    ```

- **인증**: 아니오

### **프로필 조회 (GET /api/v1/users/me)**

- **설명**: 로그인한 사용자의 프로필을 조회한다.
- **응답 예시 (성공)**:

    ```json
    {
      "code": "200-SUCCESS",
      "msg": "프로필 조회 성공",
      "data": {
        "id": 1,
        "email": "user@example.com",
        "name": "홍길동",
        "sex": "MALE",
        "age": 23,
        "phoneNum": "010-1234-5678",
        "location": "Seoul",
        "role": "ROLE_USER",
        "createdAt": "2026-12-09T10:00:00",
        "modifiedAt": "2026-12-09T12:30:00"
      }
    }
    ```

  처음 로그인한 사용자는 `sex`, `age`, `phoneNum`, `location`이 `null`이다.
- **응답 예시 (에러)**: 401 (토큰 없음 또는 만료)
- **인증**: 예

### **프로필 수정 (PUT /api/v1/users/me)**

- **설명**: 이름, 나이, 성별, 연락처, 주소를 수정한다. 이메일은 구글 계정 값을 따르므로 수정할 수 없다.
- **요청 예시 (JSON)**:

    ```json
    {
      "name": "홍길동",
      "age": 23,
      "sex": "MALE",
      "phoneNum": "010-8765-4321",
      "location": "Busan"
    }
    ```

  - `name`: 2~50자, `location`: 2~100자, `phoneNum`: `010-1234-5678` 형식
- **응답 예시 (성공)**: 프로필 조회와 같은 형식, `msg`는 "프로필 수정 성공"
- **응답 예시 (에러)**: 400 (입력 값 오류), 401 (인증 필요)
- **인증**: 예

### **유저 환불 (POST /api/v1/payments/{paymentKey}/cancel)**

- **설명**: 승인된 결제를 paymentKey로 취소합니다. 취소 이유를 cancelReason에 추가해야 합니다.
- 쿠키에 accessToken 포함
- **요청 예시 (JSON)**:

    ```json
    {
        "cancelReason": "단순 변심"
    }
    ```

- **응답 예시 (성공)**:

    ```json
    {
        "code": "200",
        "msg": "결제 취소 완료",
        "data": {
            "paymentKey": "tviva20250507101731LhTC6",
            "orderId": "order-1746580651517",
            "status": "PARTIAL_CANCELED",
            "method": "카드",
            "totalAmount": 1000,
            "receiptUrl": "https://dashboard.tosspayments.com/receipt/redirection?transactionId=tviva20250507101731LhTC6&ref=PX",
            "cancels": [
                {
                    "cancelAmount": 1000,
                    "canceledAt": "2025-05-07T10:18:08",
                    "cancelReason": "단순 변심"
                }
            ]
        }
    }
    ```

- 인증 오류

    ```json
    {
      "code": 401,
      "msg": "인증이 필요합니다.",
      "data": null
    }
    ```

- **인증**: 예

---

## 2. 마이페이지 기능 API

~~현재 구매 이력 조회 기능의 response가 구매 상세 조회 기능의 response로 사용되고 있습니다.
추후 `구매 이력 조회 리스트`와 `구매 상세 조회`로 분리하여 진행 예정입니다.~~

수정 완료

### **구매 이력 조회 (GET /api/v1/users/me/purchases)**

- **설명**: 로그인한 사용자의 전체 구매 이력을 조회합니다.
- **요청 예시**: `GET /users/me/purchases` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "구매 이력 조회 성공",
      "data": [
        {
          "purchaseId": 5001,
          "itemName": "뮤지컬 공연 A",
          "amount": 80000,
          "purchaseDate": "2025-04-24T13:30:00",
          "paymentMethod": "TOSS",
          "paymentStatus": "PAID"
        },
        {
          "purchaseId": 5002,
          "itemName": "콘서트 B",
          "amount": 50000,
          "paymentMethod": "TOSS",
          "purchaseDate": "2025-03-20T20:00:00",
          "paymentStatus": "PAID"
        }
      ]
    }
    ```

- **응답 예시 (에러)**: (인증 필요)

    ```json
    {
      "code": 401,
      "msg": "로그인이 필요합니다.",
      "data": null
    }
    
    ```

- **인증**: 예

### **구매 상세 조회 (GET api/v1/user/me/purchases/{purchaseId})**

- **설명**: 특정 구매 내역의 상세 정보를 조회합니다.
- **요청 예시**: `GET /purchases/5001` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
        "status": "200-SUCCESS",
        "message": "구매 이력 조회 성공",
        "data": {
            "purchases": [
                {
                    "purchaseId": 5001,
                    "eventId": 123,           // 추가된 필드
                    "itemName": "콘서트 티켓",
                    "amount": 150000,
                    "purchaseDate": "2024-03-15T14:30:00",
                    "paymentMethod": "CARD",
                    "paymentStatus": "DONE",
                    "tickets": [
                        {
                            "ticketId": 10,
                            "seatLocation": "A1"
                        },
                        {
                            "ticketId": 11,
                            "seatLocation": "A2"
                        }
                    ]
                }
            ]
        }
    }
    ```

- **응답 예시 (에러)**: (존재하지 않는 구매)

    ```json
    {
      "code": 404,
      "msg": "구매 내역을 찾을 수 없습니다.",
      "data": null
    }
    
    ```

- **인증**: 예

## 3. 티켓 구매 및 결제 API

### 흐름

```
대기열 등록(POST, queue-server)
  → 2초마다 폴링(GET, queue-server)
      IN_ENTRY: 순번 표시, 계속 폴링
      IN_PROGRESS: main-server로 이동
      EXPIRED: 대기열에서 제거됨 (30초 이상 폴링 없음 또는 입장 후 10분 경과)
  → 좌석 조회·선택(main-server, ENTRY_TOKEN 확인)
  → 결제 사전 등록 → 토스 결제 → 결제 승인
```

대기열 API는 queue-server(`:9001`)가 처리하고, `ROLE_USER`만 호출할 수 있다. 응답은 공통 래퍼(`code`, `msg`, `data`) 없이 아래 객체를 그대로 반환한다.

| 필드 | 설명 |
|---|---|
| `eventId` | 행사 ID |
| `userId` | 사용자 ID |
| `status` | `IN_ENTRY`(대기 중), `IN_PROGRESS`(입장 가능), `EXPIRED`(대기열에 없음) |
| `order` | `IN_ENTRY`일 때 남은 순번(1부터), 그 외 `null` |
| `token` | `IN_PROGRESS`일 때 입장 토큰 값(eventId), 그 외 `null`. 실제 검증은 main-server가 userId로 Redis를 조회한다 |

### **대기열 등록 (POST /api/v1/events/{event-id}/tickets/waiting)**

- **설명**: 행사 대기열에 등록한다. 이미 대기 중이거나 입장 가능한 상태면 순번을 유지한 채 현재 상태를 반환한다. 동시에 여러 번 요청해도 처음 받은 순번만 남는다.
- **응답 예시 (JSON)**:

    ```json
    {
      "eventId": 1,
      "userId": 4,
      "status": "IN_ENTRY",
      "order": 123,
      "token": null
    }
    ```

- **인증**: 예 (`ROLE_USER`)

### **대기열 상태 조회 (GET /api/v1/events/{event-id}/tickets/waiting)**

- **설명**: 폴링용 API. 클라이언트는 2초마다 호출한다. 대기 중이면 마지막 폴링 시각을 갱신하며, 30초 동안 호출이 없으면 대기열에서 제거된다.
- **응답 예시 (입장 가능)**:

    ```json
    {
      "eventId": 1,
      "userId": 4,
      "status": "IN_PROGRESS",
      "order": null,
      "token": "1"
    }
    ```

- **응답 예시 (대기열에 없음)**:

    ```json
    {
      "eventId": 1,
      "userId": 4,
      "status": "EXPIRED",
      "order": null,
      "token": null
    }
    ```

- **인증**: 예 (`ROLE_USER`)

별도의 대기열 취소 API는 없다. 폴링을 멈추면 30초 뒤 자동으로 제거된다.

### **좌석 조회 (GET /api/v1/event/{event-id}/seats)**

- **설명** : 행사의 좌석 레이아웃을 조회합니다.
- **응답 예시 ( 성공 )**:

    ```json
    {
        "code": "200",
        "msg": "좌석 조회 성공",
        "data": {
            "seats": [
                {
                    "seatId": 243,
                    "location": "A1",
                    "grade": "A",
                    "available": true
                },
                {
                    "seatId": 244,
                    "location": "A2",
                    "grade": "S",
                    "available": true
                },
                ...
            ],
            "layout": [
                [
                    null,
                    null,
                    "A1",
                    "A2",
                    "A3",
                    null,
                    null
                ],
                [
                    "B1",
                    "B2",
                    "B3",
                    "B4",
                    "B5",
                    "B6",
                    "B7"
                ]
            ]
        }
    }
    ```

- **응답 예시 ( 실패 → 해당하는 이벤트 ID가 존재하지 않을 때 )**:

    ```json
    {
    	"code": 404,
    	"msg" : "행사가 존재하지 않습니다."
    }
    ```

### **좌석 선택 (POST /api/v1/event/{event-id}/seats)**

- **설명**: 대기열을 통과한 사용자가 희망하는 좌석(최대 4개)을 선택합니다.
- 요청 예시(JSON)
- data: seat - [seat1, seat2, seat3, seat4] → 고정 LIST

    ```json
    {
    	"seatList": ["1", "2"],
    	"ticketCount": 2
    }
    ```

    ```json
    {
    	"code": 200,
    	"msg": "좌석 선택 완료",
    	"data": {
    			"seatList": ["A1", "A2"]
    	}
    }
    ```

### **좌석 취소 (DELETE /api/v1/event/{event-id}/seats)**

- 설명 : 선택한 좌석을 취소합니다. → 좌석을 선택할 때 락을 걸건지
- 요청 예시 (JSON) → seat의 id를 담은 List

    ```json
    {
    	"seatList":[ "1", "2" ]
    }
    ```

- 응답 예시 ( 성공 )

    ```json
    {
    	"code": 200,
    	"msg": "좌석 취소 성공"
    }
    ```

- 실패

    ```java
    {
    	"code": 404,
    	"msg": "해당 좌석을 찾을 수 없습니다.",
    }
    ```

---

결제 플로우

좌석 고르고 구매 버튼 클릭 → api 호출 ( metadata )Uuid 생성해서 Payment 객체를 생성. 결제 상태가 결제 진행중. Uuid : Payment 객체의 ID, → 결제 페이지 팝업 → api
호출 결제 진행 → 결제 UUID 가 업데이트 됨. 결제 상태가 결제 완료로 변경. → ticket 객체 생성 및 저장.

- ID (Primary Key)
- 결제 UUID
- 사용자 ID (Foreign Key)
- 구매 일시
- 결제 금액
- 결제 수단
- 결제 상태 ( 결제 진행중 / 결제 완료 / 결제 취소 )

### 결제 사전 등록 (POST /api/v1/**payments**/init)

- **설명**: 사용자가 “결제하기” 버튼을 누른 직후, requestPayment() 호출 직전에 호출되는 api입니다.
- 요청

```json
{
  "eventId": 1,
  "amount": 1000
}
```

- 응답

```json
{
  "code": "200",
  "message": "결제 준비 완료",
  "data": {
    "puchaseId": 1,
    "status": "IN_PROGRESS"
  }
}
```

### 티켓 구매 (POST /api/v1/payments/confirm)

- **설명:** **결제 완료 후 successUrl로 리다이렉트 되었을 때**, 프론트에서 호출
  사용자가 좌석을 선택하지 않는 행사의 티켓을 구매합니다.
  시스템에서 자동으로 좌석을 배정하고, 결제 후 티켓을 생성합니다.
- 요청

```json
{
  "purchaseId": 50,
  "paymentKey": "tviva20250502114628Tfml5",
  "orderId": "order-1746153988430",
  "amount": 1000
}
```

- 응답

```json
{
  "code": "200",
  "msg": "결제 승인 완료",
  "data": {
    "paymentKey": "tviva20250502114628Tfml5",
    "orderId": "order-1746153988430",
    "orderName": "지정석 2매",
    "totalAmount": 1000,
    "status": "DONE",
    "method": "카드",
    "approvedAt": "2025-05-02T02:46:53",
    "receipt": {
      "url": "https://dashboard.tosspayments.com/receipt/redirection?transactionId=tviva20250502114628Tfml5&ref=PX"
    }
  }
}
```

[흐름](https://www.notion.so/1df3550b7b5580e180ceda3b28993f26?pvs=21)

---

## 4. 알림 API

### **알림 구독 (GET /api/v1/notifications/subscribe)**

- **설명**: 시스템 이벤트 발생 시에 알림을 생성하고, 이를 토스트 메시지로 즉시 보여주는 기능
- **요청 예시**: `GET /api/v1/notifications/subscribe`  (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "알림 구독 성공",
      "data": null
    }
    ```

- **응답 예시 (에러)**: (인증 실패)

    ```json
    {
      "code": 401,
      "msg": "로그인이 필요합니다.",
      "data": null
    }
    ```

- **인증**: 예

### **알림 목록 조회 (GET /api/v1/notifications)**

- **설명**: 로그인한 사용자의 모든 알림 내역을 조회합니다.
- **요청 예시**: `GET /notifications` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "알림 목록 조회 성공",
      "data": [
        {
          "notificationId": 3001,
          "type": "SYSTEM",
          "content": "예매가 완료되었습니다.",
          "sentAt": "2025-04-24T13:30:05",
          "isRead": false
        },
        {
          "notificationId": 3002,
          "type": "SYSTEM",
          "content": "오늘 개최되는 이벤트가 있습니다.",
          "sentAt": "2025-04-24T08:00:00",
          "isRead": true
        }
      ]
    }
    ```

- **응답 예시 (에러)**: (인증 실패)

    ```json
    {
      "code": 401,
      "msg": "로그인이 필요합니다.",
      "data": null
    }
    ```

- **인증**: 예

### **알림 상세 조회 (GET /api/v1/notifications/{id})**

- **설명**: 특정 알림의 상세 내용을 조회하고, 읽음 상태를 업데이트할 수 있습니다.
- **요청 예시**: `GET /notifications/3001` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "알림 조회 성공",
      "data": {
        "notificationId": 3001,
        "type": "SYSTEM",
        "content": "예매가 완료되었습니다.",
        "sentAt": "2025-04-24T13:30:05",
        "isRead": true
      }
    }
    ```

- **응답 예시 (에러)**: (알림 없음)

    ```json
    {
      "code": 404,
      "msg": "해당 알림을 찾을 수 없습니다.",
      "data": null
    }
    ```

- **인증**: 예

### **알림 생성 (POST /api/v1/notifications)**

- **설명**: (관리자/시스템 전용) 특정 사용자에게 새로운 알림을 생성합니다.
- **요청 예시 (JSON)**:

    ```json
    {
      "userId": 1,
      "type": "SYSTEM",
      "content": "관리자 공지사항이 등록되었습니다."
    }
    ```

- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "알림 생성 성공",
      "data": {
        "notificationId": 3003,
        "userId": 1,
        "type": "SYSTEM",
        "content": "관리자 공지사항이 등록되었습니다.",
        "sentAt": "2025-04-24T14:00:00"
      }
    }
    ```

- **응답 예시 (에러)**: (잘못된 요청)

    ```json
    {
      "code": 400,
      "msg": "유효하지 않은 요청입니다.",
      "data": null
    }
    
    ```

- **인증**: 예 (관리자 권한 필요)

### **미읽음 알림 조회 (GET /api/v1/notifications/unread)**

- **설명**: 로그인한 사용자의 읽지 않은 알림을 페이지네이션 형태로 조회합니다.
- **요청 예시**: `GET /notifications/unread` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "미읽은 알림 조회 성공",
      "data": {
        "content": [
          {
            "notificationId": 3001,
            "type": "SYSTEM",
            "content": "예매가 완료되었습니다.",
            "sentAt": "2025-04-24T13:30:05",
            "isRead": false
          },
          {
            "notificationId": 3005,
            "type": "EVENT",
            "content": "내일 행사가 진행됩니다.",
            "sentAt": "2025-04-23T10:15:20",
            "isRead": false
          }
        ],
        "pageable": {
          "pageNumber": 0,
          "pageSize": 20,
          "sort": {
            "orders": [
              {
                "direction": "DESC",
                "property": "sentAt"
              }
            ]
          },
          "offset": 0,
          "paged": true,
          "unpaged": false
        },
        "totalElements": 5,
        "totalPages": 1,
        "last": true,
        "size": 20,
        "number": 0,
        "sort": {
          "orders": [
            {
              "direction": "DESC",
              "property": "sentAt"
            }
          ]
        },
        "numberOfElements": 2,
        "first": true,
        "empty": false
      }
    }
    ```

- **응답 예시 (에러)**: (인증 실패)

    ```json
    {
      "code": 401,
      "msg": "로그인이 필요합니다.",
      "data": null
    }
    ```

### **알림 삭제 - 단건 (DELETE /api/v1/notifications/{id})**

- **설명**: 특정 ID의 알림을 삭제합니다.
- **응답 예시 (성공)**:

    ```json
    {
      "code": "200-SUCCESS",
      "msg": "알림 삭제 성공",
      "data": null
    }
    ```

- **응답 예시 (에러)**: (알림이 없거나 권한이 없는 경우)

    ```json
    {
      "code": "400-BAD_REQUEST",
      "msg": "해당 알림을 찾을 수 없습니다.",
      "data": null
    }
    ```

- **인증**: 예 (사용자 본인의 알림만 삭제 가능)

### **알림 삭제 - 다건 (DELETE /api/v1/notifications)**

- **설명**: 여러 개의 알림을 동시에 삭제합니다.
- **요청 예시 (JSON)**:

    ```json
    {
      "notificationIds": [11, 12, 13]
    }
    ```

- **응답 예시 (성공)**:

    ```json
    {
      "code": "200-SUCCESS",
      "msg": "알림 삭제 성공",
      "data": null
    }
    ```

- **응답 예시 (에러)**: (일부 알림에 대한 권한이 없는 경우)

    ```json
    {
      "code": "400-BAD_REQUEST",
      "msg": "일부 알림에 접근할 권한이 없습니다.",
      "data": null
    }
    ```

- **인증**: 예 (사용자 본인의 알림만 삭제 가능)

### **알림 삭제 - 전체 (DELETE /api/v1/notifications/all)**

- **설명**: 현재 로그인한 사용자의 모든 알림을 삭제합니다.
- **응답 예시 (성공)**:

    ```json
    {
      "code": "200-SUCCESS",
      "msg": "모든 알림 삭제 성공",
      "data": null
    }
    ```

- **응답 예시 (에러)**: (인증 실패 시)

    ```json
    {
      "code": "401-UNAUTHORIZED",
      "msg": "인증에 실패했습니다.",
      "data": null
    }
    ```

- **인증**: 예 (로그인 필요)
- **참고**: 사용자의 모든 알림을 영구적으로 삭제

## 5. 행사 조회 및 상세 API

### **이벤트 목록 조회 (GET /api/v1/events)**

- **설명**: 전체 이벤트 목록을 조회합니다. 필터(장르, 날짜 등)는 쿼리 파라미터로 전달할 수 있습니다.
- location : 실제 주소
- hallName : 행사장의 이름
- **요청 예시**: `GET /events?type=2&startDate=2025-05-01`
    - 필터 종류
        - 지역별 (`location= 서울/부산/...`)
            - 시 별로 필터링합니다.
        - 금액대별( `minPrice=&maxPrice=`)
            - 가격은 가장 저렴한 티켓을 기준으로 검색합니다.
        - 타입별 ( `type=` 뮤지컬, 콘서트, 스포츠, 전시 , … )
        - 티켓팅 가능 상태 : (`status=`티켓팅이 “종료된 / 진행중인 / 예정인” 행사 )
        - 일자별 (`startDate=&endDate=` )
    - 제목으로 검색 ( `title=` )

      ![image.png](attachment:26deb07b-a27f-41e0-82a0-9fc1fb5315a2:image.png)

- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "이벤트 목록 조회 성공",
      "data": [
        {
          "eventId": 10,
          "title": "뮤지컬 공연 A",
          "type": "MUSICAL",
           "manager_id": 12,
          "thumbnailUrl": "https://example.com/thumb.jpg",
          "status": "AVAILABLE",
          "startDate": "2025-05-10T19:00:00",
          "endDate": "2025-05-10T21:00:00",
          "location": "Seoul Art center",
          "hallName": "Art center",
          "price": 20000
        },
        {
          "eventId": 11,
          "title": "콘서트 B",
          "type": "CONCERT",
           "manager_id": 13,
          "thumbnailUrl": "https://example.com/thumb2.jpg",
          "startDate": "2025-05-15T18:00:00",
          "endDate": "2025-05-15T20:00:00",
          "status": "AVAILABLE",
          "location": "Seoul Olympic Stadium",
          "hallName": "Art center",
          "price": 20000
        }
      ]
    }
    ```

- **응답 예시 (에러)**: (잘못된 필터 값)

    ```json
    {
      "code": 400,
      "msg": "유효하지 않은 쿼리 파라미터입니다.",
      "data": null
    }
    ```

- **인증**: 불필요

### **이벤트 상세 조회 (GET /api/v1/events/{id})**

- **설명**: 특정 이벤트의 상세 정보를 조회합니다.
- **요청 예시**: `GET /events/10`
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "이벤트 상세 조회 성공",
      "data": {
        "eventId": 10,
        "title": "뮤지컬 공연 A",
        "type": "MUSICAL",
        "description": "화려한 뮤지컬 공연입니다.",
        "restriction": "촬영 금지",
        "thumbnailUrl": "https://example.com/thumb.jpg",
        "startDate": "2025-05-10T19:00:00",
        "endDate": "2025-05-10T21:00:00",
        "location": "Seoul Arts Center",
        "hallName": "Arts center",
        "seatCount": 500,
        "price": 40000,
        "bookingStart": "2025-04-01T10:00:00",
        "bookingEnd": "2025-05-09T23:59:59"
        "agelimit": 15,
        "viewCount": 123,
        "created_at":"2025-03-01T10:00:00",
        "modified_at":"2025-03-01T10:00:00",
        "status": "AVAILABLE"   
      }
    }
    ```

- **응답 예시 (에러)**: (이벤트 없음)

    ```json
    {
      "code": 404,
      "msg": "해당 이벤트를 찾을 수 없습니다.",
      "data": null
    }
    ```

- **인증**: 불필요

### **남은 좌석수 조회 (GET /api/v1/events/{id}/seats)**

- **설명**: 특정 이벤트의 남은 좌석 숫자를 조회합니다.
- **요청 예시**: `GET /events/10/seats`
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "좌석 정보 조회 성공",
      "data": {
    	  "available": 12
    	}
    }
    ```

- **응답 예시 (에러)**: (이벤트 없음)

    ```json
    {
      "code": 404,
      "msg": "이벤트를 찾을 수 없습니다.",
      "data": null
    }
    ```

- **인증**: 불필요

### **카테고리 목록 조회 (GET /api/v1/event-types)**

- **설명**: 이벤트 장르(종류) 목록을 조회합니다.
- **요청 예시**: `GET /event-types`
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "이벤트 유형 조회 성공",
      "data": [
        {"typeId": 1, "name": "MUSICAL"},
        {"typeId": 2, "name": "CONCERT"},
        {"typeId": 3, "name": "THEATER"}
      ]
    }
    
    ```

- **응답 예시 (에러)**: (서버 오류)

    ```json
    {
      "code": 500,
      "msg": "서버 에러가 발생했습니다.",
      "data": null
    }
    
    ```

- **인증**: 불필요

## 6. 매니저 기능 API

### **이벤트 생성 (POST /api/v1/manager/events)**

- **설명**: 매니저가 새로운 이벤트를 등록합니다.
- **요청 예시 (JSON)**:

    ```json
    {
        "title": "뮤지컬 공연 A",
        "type": "MUSICAL",
        "description": "화려한 뮤지컬 공연입니다.",
        "restriction": "촬영 금지",
        "thumbnailUrl": "https://example.com/thumb.jpg",
        "startDate": "2025-05-10T19:00:00",
        "endDate": "2025-05-10T21:00:00",
        "location": "Seoul Arts Center",
        "hallName": "Arts center",
        "seatCount": 10,
        "layout": {
          "layout": [
              [
                  null,
                  null,
                  "A1",
                  "A2",
                  "A3",
                  null,
                  null
              ],
              [
                  "B1",
                  "B2",
                  "B3",
                  "B4",
                  "B5",
                  "B6",
                  "B7"
              ]
          ],
          "seat": {
              "A1": {
                  "grade": "A"
              },
              "A2": {
                  "grade": "S"
              },
              "A3": {
                  "grade": "S"
              },
              "B1": {
                  "grade": "A"
              },
              "B2": {
                  "grade": "A"
              },
              "B3": {
                  "grade": "A"
              },
              "B4": {
                  "grade": "A"
              },
              "B5": {
                  "grade": "A"
              },
              "B6": {
                  "grade": "A"
              },
              "B7": {
                  "grade": "A"
              }
          }
        },
        "price": [
    	    {
    		    "grade": "A",
    		    "amount": 50000
    		  },
    		  {
    			  "grade": "S",
    				"amount": 100000
    			}
    		],
        "bookingStart": "2025-04-01T10:00:00",
        "bookingEnd": "2025-05-09T23:59:59",
        "agelimit": 15 
    }
    ```

- **응답 예시 (성공)**:

    ```json
    {
        "eventId": 1,
        "title": "뮤지컬 공연 A",
        "type": "MUSICAL",
        "description": "화려한 뮤지컬 공연입니다.",
        "restriction": "촬영 금지",
        "thumbnailUrl": "https://example.com/thumb.jpg",
        "startDate": "2025-05-10T19:00:00",
        "endDate": "2025-05-10T21:00:00",
        "location": "Seoul Arts Center",
        "hallName": "Arts center",
        "seatCount": 10,
        "layout": {
            "layout": [
                [
                    null,
                    null,
                    "A1",
                    "A2",
                    "A3",
                    null,
                    null
                ],
                [
                    "B1",
                    "B2",
                    "B3",
                    "B4",
                    "B5",
                    "B6",
                    "B7"
                ]
            ],
            "seat": {
                "A1": {
                    "grade": "A"
                },
                "A2": {
                    "grade": "S"
                },
                "A3": {
                    "grade": "S"
                },
                "B1": {
                    "grade": "A"
                },
                "B2": {
                    "grade": "A"
                },
                "B3": {
                    "grade": "A"
                },
                "B4": {
                    "grade": "A"
                },
                "B5": {
                    "grade": "A"
                },
                "B6": {
                    "grade": "A"
                },
                "B7": {
                    "grade": "A"
                }
            }
        },
        "price": [
            {
                "grade": "A",
                "amount": 50000
            },
            {
                "grade": "S",
                "amount": 100000
            }
        ],
        "bookingStart": "2025-04-01T10:00:00",
        "bookingEnd": "2025-05-09T23:59:59",
        "agelimit": 10,
        "createdAt": "2025-05-09T23:59:59",
        "modifiedAt":"2025-05-09T23:59:59",
        "status": "available"
    }
    ```

- **응답 예시 (에러)**: (필수 항목 누락)

    ```json
    {
      "code": 400,
      "msg": "필수 입력 항목이 누락되었습니다.",
      "data": null
    }
    ```

- **인증**: 예 (매니저 권한 필요, `Authorization: Bearer <token>`)

### **이벤트 수정 (PUT /api/v1/manager/events/{event-Id})**

- **설명**: 매니저가 기존 이벤트 정보를 수정합니다.
- **요청 예시 (JSON)**:

    ```json
    {
        "title": "바뀐 뮤지컬 공연 A",
        "type": "MUSICAL",
        "description": "바뀐 화려한 뮤지컬 공연입니다.",
        "restriction": "바뀐 촬영 금지",
        "thumbnailUrl": "https://example.com/바뀐-thumb.jpg",
        "location": "바뀐 Seoul Arts Center",
        "hallName": "바뀐 Arts center",
        "seatCount": 12,
        "layout": {
            "layout": [
                [
                    null,
                    null,
                    "A1",
                    "A2",
                    "A3",
                    "A4",
                    "A5"
                ],
                [
                    "B1",
                    "B2",
                    "B3",
                    "B4",
                    "B5",
                    "B6",
                    "B7"
                ]
            ],
            "seat": {
                "A1": {
                    "grade": "A"
                },
                "A2": {
                    "grade": "S"
                },
                "A3": {
                    "grade": "S"
                },
                "A4": {
                    "grade": "S"
                },
                "A5": {
                    "grade": "S"
                },
                "B1": {
                    "grade": "A"
                },
                "B2": {
                    "grade": "A"
                },
                "B3": {
                    "grade": "A"
                },
                "B4": {
                    "grade": "A"
                },
                "B5": {
                    "grade": "A"
                },
                "B6": {
                    "grade": "A"
                },
                "B7": {
                    "grade": "A"
                }
            }
        },
        "price": [
            {
                "grade": "A",
                "amount": 50000
            },
            {
                "grade": "S",
                "amount": 100000
            }
        ],
        "agelimit": 18
    }
    ```

- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "이벤트 수정 성공",
      "data": {
    	    "eventId": 1,
    	    "title": "바뀐 뮤지컬 공연 A",
    	    "type": "MUSICAL",
    	    "description": "바뀐 화려한 뮤지컬 공연입니다.",
    	    "restriction": "바뀐 촬영 금지",
    	    "thumbnailUrl": "https://example.com/바뀐-thumb.jpg",
    	    "startDate": "2025-05-10T19:00:00",
    	    "endDate": "2025-05-10T21:00:00",
    	    "location": "바뀐 Seoul Arts Center",
    	    "hallName": "바뀐 Arts center",
    	    "seatCount": 12,
    	    "layout": {
    	        "layout": [
    	            [
    	                null,
    	                null,
    	                "A1",
    	                "A2",
    	                "A3",
    	                "A4",
    	                "A5"
    	            ],
    	            [
    	                "B1",
    	                "B2",
    	                "B3",
    	                "B4",
    	                "B5",
    	                "B6",
    	                "B7"
    	            ]
    	        ],
    	        "seat": {
    	            "A1": {
    	                "grade": "A"
    	            },
    	            "A2": {
    	                "grade": "S"
    	            },
    	            "A3": {
    	                "grade": "S"
    	            },
    	            "A4": {
    	                "grade": "S"
    	            },
    	            "A5": {
    	                "grade": "S"
    	            },
    	            "B1": {
    	                "grade": "A"
    	            },
    	            "B2": {
    	                "grade": "A"
    	            },
    	            "B3": {
    	                "grade": "A"
    	            },
    	            "B4": {
    	                "grade": "A"
    	            },
    	            "B5": {
    	                "grade": "A"
    	            },
    	            "B6": {
    	                "grade": "A"
    	            },
    	            "B7": {
    	                "grade": "A"
    	            }
    	        }
    	    },
    	    "price": [
    	        {
    	            "grade": "A",
    	            "amount": 50000
    	        },
    	        {
    	            "grade": "S",
    	            "amount": 100000
    	        }
    	    ],
    	    "bookingStart": "2025-04-01T10:00:00",
    	    "bookingEnd": "2025-05-09T23:59:59",
    	    "agelimit": 18,
    	    "createdAt": "2025-05-09T23:59:59",
    	    "modifiedAt":"2025-05-12T23:59:59",
    	    "status": "AVAILABLE"
    	}
    }
    ```

- **응답 예시 (에러)**: (권한 없음)

    ```json
    {
      "code": 403,
      "msg": "해당 이벤트를 수정할 권한이 없습니다.",
      "data": null
    }
    
    ```

- **인증**: 예 (매니저 권한)

### **이벤트 삭제 (PATCH /api/v1/manager/events/{eventId})**

- **설명**: 매니저가 특정 이벤트를 삭제합니다. 이벤트의 상태가 “삭제됨”으로 변경됩니다.
- **요청 예시**: `DELETE /manager/events/12` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "이벤트 삭제 성공",
      "data": null
    }
    ```

- **응답 예시 (에러)**: (이벤트 없음)

    ```json
    {
      "code": 404,
      "msg": "해당 이벤트를 찾을 수 없습니다.",
      "data": null
    }
    ```

- **인증**: 예 (매니저 권한)

### **자신이 작성한 이벤트 목록 (GET /api/v1/manager/events)**

- **설명**: 매니저가 자신이 등록한 이벤트 목록을 조회합니다.
- **요청 예시**: `GET /manager/events` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "매니저 이벤트 목록 조회 성공",
      "data": [
         {
          "eventId": 1,
          "title": "뮤지컬 공연 A",
          "type": "MUSICAL",
          "thumbnailUrl": "https://example.com/thumb.jpg",
          "status": "AVAILABLE",
          "startDate": "2025-05-10T19:00:00",
          "endDate": "2025-05-10T21:00:00",
          "location": "Seoul Art center",
          "hallName": "Art center",
          "price": 20000
        },
        {
          "eventId": 2,
          "title": "뮤지컬 공연 B",
          "type": "MUSICAL",
          "thumbnailUrl": "https://example.com/thumb.jpg",
          "status": "AVAILABLE",
          "startDate": "2025-05-10T19:00:00",
          "endDate": "2025-05-10T21:00:00",
          "location": "Seoul Art center",
          "hallName": "Art center",
          "price": 10000
        },
        {
          "eventId": 2,
          "title": "뮤지컬 공연 C",
          "type": "MUSICAL",
          "thumbnailUrl": "https://example.com/thumb.jpg",
          "status": "REMOVED",
          "startDate": "2025-05-10T19:00:00",
          "endDate": "2025-05-10T21:00:00",
          "location": "Seoul Art center",
          "hallName": "Art center",
          "price": 30000
        }
      ]
    }
    ```

- **응답 예시 (에러)**: (권한 없음)

    ```json
    {
      "code": 403,
      "msg": "권한이 없는 요청입니다.",
      "data": null
    }
    ```

- **인증**: 예 (매니저 권한)

### **행사의 티켓 구매 내역 조회 (GET /api/v1/manager/{eventId}/purchases)**

- **설명**: 매니저가 행사의 구매 내역을 조회합니다.
- **요청 예시**: `GET /api/v1/manager/purchases` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "구매 내역 조회 성공",
      "data": [
      {
        "purchaseId": 5001,
        "userId" :1,
        "userName": "홍길동",
        "userEmail": "example@google.com"
        "payment_status": "CANCELED",
        "ticket_id": [10,11,12,13],
        "amount": 150,000
      },
      {
        "purchaseId": 5022,
        "userId" :2,
        "userName": "아무개",
        "userEmail": "example@google.com"
        "payment_status": "CANCELED",
        "ticket_id": [43,44,45,46],
        "amount": 350,000
      },
      ...
      ]
    }
    
    ```

- **응답 예시 (에러)**: (존재하지 않는 eventId)

    ```json
    {
      "code": 404,
      "msg": "잘못된 이벤트 ID 입니다.",
      "data": null
    }
    
    ```

- **인증**: 예 (매니저 권한)

### **매니저 환불 처리 (POST /api/v1/manager/purchases/{purchase-id}/refund)**

- **설명**: 매니저가 특정 구매 건에 대해 환불을 처리합니다.
- **요청 예시**: `POST /manager/purchases/5001/refund` (쿠키에 토큰 포함)
- 단건/다건

    ```json
    {
    	purchaseIds:[5001, 5002],
    	eventId: null
    }
    ```

- 일괄

    ```json
    {
    	purchaseIds: null,
    	eventId: 10
    }
    ```

- Purchase 테이블에 새로운 열을 추가하는걸로 처리
    - payment_status = CANCELED
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "환불 처리 성공",
      "data": {
        "purchaseId": 5001,
        "userId" :1,
        "payment_status": "CANCELED",
        "ticket_id": [10,11,12,13],
        "refundAmount": 80000,
        "refundDate": "2025-04-24T15:00:00"
      }
    }
    
    ```

- **응답 예시 (에러)**: (이미 환불된 구매)

    ```json
    {
      "code": 409,
      "msg": "이미 환불 처리된 구매입니다.",
      "data": null
    }
    
    ```

- **인증**: 예 (매니저 권한)

### ~~행사의 티켓을 구매한 사용자 조회( GET /api/v1/manager/events/{event-id}/buyers)~~

- **~~설명:** event-id에 해당하는 행사의 티켓을 구매한 사용자의 리스트를 조회합니다.~~
- ~~응답 예시~~

    ```json
    {
      "code": 200,
      "msg": "사용자 목록 조회 성공",
      "data": [
    		{
    		    "id": 1,
    		    "email": "user@example.com",
    		    "name": "홍길동",
    		    "phoneNum": "010-1234-5678",
    		    "role": "USER",
    		    "createdAt": "2025-04-24T10:00:00",
    		    "modifiedAt": "2025-04-24T12:30:00"
    		}
      ]
    }
    ```

- ~~인증 : 필요~~

  ~~로그인한 매니저는 자신의 행사의 구매자만 조회할 수 있습니다.~~

---

### **이미지 업로드 (POST /api/v1/images)**

- **설명**: 공연 썸네일을 main-server 디스크에 저장한다. multipart 필드 `file`, 5MB 이하.
  - 형식은 파일 이름이 아니라 파일 앞부분의 바이트로 판별한다. JPG, PNG, WEBP, GIF, AVIF만 허용하고 HEIC, SVG는 거부한다.
  - 파일명은 서버가 UUID로 새로 만든다.
- **응답 예시 (성공)**:

    ```json
    {
      "code": "200",
      "msg": "이미지 업로드 성공",
      "data": { "url": "https://localhost:3001/api/v1/images/2f1c...e9.png" }
    }
    ```

- **응답 예시 (에러)**: 400 (허용하지 않는 형식), 413 (5MB 초과), 401/403 (권한 없음)
- **인증**: 예 (`ROLE_MANAGER`, `ROLE_ADMIN`)

### **이미지 조회 (GET /api/v1/images/{uuid}.{ext})**

- **설명**: 업로드한 이미지를 반환한다. 파일 내용이 바뀌지 않으므로 1년 캐시를 건다. 없는 파일은 404.
- **인증**: 아니오

## 7. 후순위

### 좋아요 토글( PUT /api/v1/events/{event-id}/like )

- 설명 : 유저가 좋아요를 누른 상태라면 좋아요를 삭제하고, 좋아요를 누르지 않은 상태라면 좋아요를 추가한다.
- 요청 예시 : `PUT /api/v1/events/{event-id}/like`
- 응답 예시

    ```json
    {
      "code": 200,
      "msg": "좋아요 추가 성공",
      "data": [
        {
          "eventId": 5001,
          "userId": 12
        }
      ]
    }
    ```

- 인증 : 필요

### 좋아요 눌렀는지 확인 ( GET /api/v1/events{event-id}/like )

- 설명 : 유저가 특정 행하세 좋아요를 눌렀는지 확인합니다.
- 요청 예시 : `GET /api/v1/events/{event-id}/like`
- 응답 예시

```json
{
  "code": 200,
  "msg": "좋아요 조회 성공",
  "data": {
    "like": True,
    "event-id": 12
  }
}
```

### **관심 행사 목록 조회 (GET /api/v1/users/me/likes)**

- **설명**: 사용자가 찜(좋아요)한 이벤트 목록을 조회합니다.
- **요청 예시**: `GET /users/me/likes` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "찜한 이벤트 목록 조회 성공",
      "data": [
        {
          "eventId": 10,
          "title": "뮤지컬 공연 A",
          "type": "MUSICAL",
          "thumbnailUrl": "https://example.com/thumb.jpg",
          "status": "AVAILABLE",
          "startDate": "2025-05-10T19:00:00",
          "endDate": "2025-05-10T21:00:00",
          "location": "Seoul Art center",
          "hallName": "Art center",
          "price": 20000
        }
        // 생략
      ]
    }
    ```

- **응답 예시 (에러)**: (찜한 이벤트 없음)

    ```json
    {
      "code": 404,
      "msg": "찜한 이벤트가 없습니다.",
      "data": null
    }
    ```

- **인증**: 예

### **티켓 판매 통계 조회 (GET /api/v1/events/{eventId}/statistics)**

- **설명**: 특정 이벤트의 판매 통계 정보를 조회합니다.
- **요청 예시**: `GET /events/10/statistics` (쿠키에 토큰 포함)
    - 연령별
    - 성별 예매율
- **응답 예시 (성공):**

    ```json
    {
    	"code": 200,
    	"msg": "통계 조회 성공",
    	"data":{
    		"age_statistics": [ 10.10, 20.30, 30.50,30.10],
    		"sex_statistics": [ 50.00, 50.00]
    	}
    }
    ```

- **인증**: 예 (매니저 권한)

운영자 기능 API

운영자도 같은 구글 로그인을 쓰며, `ROLE_ADMIN` 계정이면 관리자 화면(main-server `/admin`, Thymeleaf)에 들어갈 수 있다. 운영자 전용 회원가입·로그인 API는 삭제했다.

### 사용자 역할 변경 (PUT /admin/api/users/{userId}/role)

- **설명**: 관리자 화면에서 사용자 역할을 바꾼다. 바뀐 역할은 해당 사용자가 다시 로그인해야 토큰에 반영된다.
- **요청 예시 (JSON)**: `{ "role": "MANAGER" }` (`USER`, `MANAGER`, `ADMIN` 중 하나)
- **인증**: 예 (`ROLE_ADMIN`)

### **사용자 목록 조회 (GET /api/v1/admin/users)**

- **설명**: 운영자가 모든 사용자 목록을 조회합니다.
- **요청 예시**: `GET /admin/users` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "사용자 목록 조회 성공",
      "data": [
    		{
    		    "id": 1,
    		    "email": "user@example.com",
    		    "name": "홍길동",
    		    "phoneNum": "010-1234-5678",
    		    "role": "USER",
    		    "createdAt": "2025-04-24T10:00:00",
    		    "modifiedAt": "2025-04-24T12:30:00"
    		}
      ]
    }
    ```

- **응답 예시 (에러)**: (권한 없음)

    ```json
    {
      "code": 403,
      "msg": "운영자 권한이 필요합니다.",
      "data": null
    }
    
    ```

- **인증**: 예 (운영자 권한)

### **사용자 상세 조회 (GET /api/v1/admin/users/{id})**

- **설명**: 운영자가 특정 사용자의 상세 정보를 조회합니다.
- **요청 예시**: `GET /admin/users/1` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "사용자 상세 조회 성공",
      "data": {
        "id": 1,
        "email": "user@example.com",
        "name": "홍길동",
        "sex": "MALE",
        "age": 23,
        "phoneNum": "010-1234-5678",
        "location": "Seoul",
        "role": "USER",
        "createdAt": "2025-04-24T10:00:00",
        "modifiedAt": "2025-04-24T12:30:00"
      }
    }
    
    ```

- **응답 예시 (에러)**: (사용자 없음)

    ```json
    {
      "code": 404,
      "msg": "해당 사용자를 찾을 수 없습니다.",
      "data": null
    }
    
    ```

- **인증**: 예 (운영자 권한)

### **사용자 정지 (DELETE /admin/users/{id})**

- **설명**: 운영자가 특정 사용자를 삭제합니다.
- 사용자 role enum을 “BANNED”로 변경
- **요청 예시**: `DELETE /admin/users/2` (쿠키에 토큰 포함)
- **응답 예시 (성공)**:

    ```json
    {
      "code": 200,
      "msg": "사용자 정지 성공",
      "data": null
    }
    
    ```

- **응답 예시 (에러)**: (권한 없음)

    ```json
    {
      "code": 403,
      "msg": "운영자 권한이 필요합니다.",
      "data": null
    }
    ```

- **인증**: 예 (운영자 권한)