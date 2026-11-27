# MOAGONGGU

해외 상품 공동구매에서 공구장과 참여자가 모집, 주문, 입금 확인, 국내 입고, 추가 비용 정산, 환불을 관리하는 웹 서비스입니다. 참여자가 동시에 주문해도 재고를 초과 예약하지 않고, 수동 계좌이체의 상태를 주문·정산·환불 기록으로 추적하는 데 초점을 맞췄습니다. 구매 방식은 **국내/해외로 구분하고 해외 구매는 국가를 기록**하지만, 해외 상품 자동 주문이나 배송비 자동 계산은 제공하지 않습니다.

이 폴더는 기존 개발용 **Private 저장소**에서 공개 가능한 코드만 선별한 취업 포트폴리오용 복사본입니다. 운영 비밀값, 개인 데이터, 원본 Git 이력과 이용 권한을 확인하지 못한 상품 이미지는 포함하지 않습니다. 개발용 프로젝트나 전체 운영 환경을 대체하지 않습니다.

시연 화면에 표시된 이름, 주소, 연락처, 계좌번호 및 기타 개인정보 형태의 값은 실제 개인정보가 아닌 테스트용 가상 데이터입니다.

## 목차

- [서비스와 구현 범위](#서비스와-구현-범위)
- [주요 기능 미리보기](#주요-기능-미리보기)
- [기술 스택과 구성](#기술-스택과-구성)
- [백엔드 문제 해결](#백엔드-문제-해결)
- [테스트와 측정 근거](#테스트와-측정-근거)
- [배포와 로컬 실행](#배포와-로컬-실행)
- [한계와 보완 자료](#한계와-보완-자료)

## 서비스와 구현 범위

**구현:** 이메일 계정 및 카카오·네이버 로그인, 공구 등록·검색·인기순·찜, 상품/재고 관리, 주문 접수와 1차금 수동 확인, 미입금 주문 취소·기한 만료, 국내 입고와 수령 정보 제출, 2차금 안내·입금 신고·수동 확인, 수동 환불 요청·심사·완료, 배송 상태 수동 관리, 주문별 비공개 1:1 문의·답변, 내부 알림·후기·공구장 프로필. 신규 공구는 `ORDER` 유형으로 등록하며 기존 `SLOT` 데이터의 조회·주문 경로를 유지합니다.

**미구현/외부 처리:** PG 자동 결제, 은행 입금 자동 대사, 실제 자동 송금·환불, 해외 쇼핑몰 자동 주문, 국제/국내 배송비 자동 산출, 택배사 API 기반 자동 추적. 계좌이체와 환불 완료는 담당자가 은행 내역과 실제 이체를 확인한 뒤 기록하는 방식입니다. 2차금의 국제배송비 총액과 주문별 국내배송비·추가 비용도 공구장이 입력합니다. 비밀번호 재설정의 Spring 구현은 아직 없습니다.

주문 상태는 `PENDING`(입금 대기) → `CONFIRMED`(공구장 1차금 확인)이며, `PENDING`만 참여자·공구장 취소 또는 기한 만료 처리할 수 있습니다. **확정 주문은 직접 취소하지 않고**, 발송 전 수동 환불 요청·심사·완료 후 `CANCELLED`로 전환합니다. 2차금 신고만으로 입금이 확정되지는 않습니다. 세부 정책: [무통장입금 주문](./backend/docs/bank-transfer-orders.md), [국내 입고·2차금](./backend/docs/inbound-and-second-payment.md), [재주문·환불](./docs/reorders-and-refunds.md).

## 주요 기능 미리보기

아래 화면의 계좌번호·주소·이름 등은 **시연용 가상 데이터이며 실제 거래가 진행되지 않습니다.** 입금 확인과 정산·배송 상태도 시연을 위해 수동으로 기록한 예시입니다.

### 대표 화면

**공구 탐색:** 모집 중인 공구를 검색·필터링하고 상품을 살펴봅니다.

![공구 검색과 상품 목록이 있는 첫 화면](./docs/images/스크린샷%202026-11-13%20150706.png)

**상품 선택:** 공구 상세에서 상품별 가격과 남은 수량을 확인합니다.

![공구 상세의 상품별 가격과 수량 선택 화면](./docs/images/스크린샷%202026-11-13%20150838.png)

**주문 접수:** 선택한 상품의 수량과 금액을 확인합니다.

![선택 상품과 주문 금액을 확인하는 주문 접수 화면](./docs/images/스크린샷%202026-11-13%20150932.png)

**배송지 수집:** 공구장이 참여자의 수령 정보 제출 현황을 관리합니다.

![참여자별 배송지 제출 현황과 마감일 관리 화면](./docs/images/스크린샷%202026-11-13%20151319.png)

**2차금 관리:** 입금 신고와 공구장의 확인 상태를 분리해 보여줍니다.

![2차금 입금 신고와 수동 확인 상태를 관리하는 화면](./docs/images/스크린샷%202026-11-13%20151823.png)

**국내 배송:** 공구장이 배송 방법과 운송장 정보를 기록합니다.

![공구장이 배송 상태와 운송장을 등록하는 화면](./docs/images/스크린샷%202026-11-13%20151920.png)

**상호 리뷰:** 수령 확인 뒤 거래 평점과 리뷰를 남깁니다.

![거래 평점과 리뷰 내용을 작성하는 화면](./docs/images/스크린샷%202026-11-13%20152410.png)

### 기능별 상세 화면

<details>
<summary>주문·1차금 (5장)</summary>

**주문 확정 전:** 상품별 금액과 무통장입금 조건을 다시 확인합니다.

![상품별 금액과 무통장입금 조건을 확인하는 화면](./docs/images/스크린샷%202026-11-13%20150939.png)

**입금 안내:** 주문 접수 뒤 가상 계좌 정보와 입금 기한을 보여줍니다.

![시연용 계좌 정보와 1차금 입금 기한 안내](./docs/images/스크린샷%202026-11-13%20150951.png)

**주문 진행:** 참여자가 입금 대기 상태와 주문 내역을 확인합니다.

![입금 대기와 주문 진행 상태를 보여주는 주문 상세 화면](./docs/images/스크린샷%202026-11-13%20151032.png)

**공구장 주문 관리:** 주문별 1차금 입금 대기와 확인 상태를 살펴봅니다.

![공구장의 주문 및 1차금 관리 화면](./docs/images/스크린샷%202026-11-13%20151109.png)

**입금 확인:** 공구장이 은행 내역 확인 후 수동 확정을 진행합니다.

![수동 입금 확인을 묻는 대화상자](./docs/images/스크린샷%202026-11-13%20151116.png)

</details>

<details>
<summary>해외 주문·국내 입고·배송지 (6장)</summary>

**해외 주문·입고:** 공구장이 해외 주문 완료와 국내 입고 단계를 관리합니다.

![해외 주문 완료와 국내 입고 상태를 관리하는 화면](./docs/images/스크린샷%202026-11-13%20151143.png)

**주문 여정:** 국내 입고 이후 배송 준비 단계가 표시됩니다.

![국내 입고 이후의 주문 여정 화면](./docs/images/스크린샷%202026-11-13%20151232.png)

**배송지 제출 요청:** 참여자에게 수령 정보 입력 기한을 알립니다.

![배송지 제출 요청과 국내 입고 완료 알림](./docs/images/스크린샷%202026-11-13%20151344.png)

**수령지 검색:** 참여자가 우편번호와 주소를 찾아 입력합니다.

![시연용 주소를 검색하는 우편번호 창](./docs/images/스크린샷%202026-11-13%20151412.png)

**수령 정보 제출:** 배송 방법, 연락처, 주소를 등록합니다.

![시연용 연락처와 주소를 입력하는 수령 정보 화면](./docs/images/스크린샷%202026-11-13%20151426.png)

**제출 현황:** 공구장이 배송지 제출 인원을 알림으로 확인합니다.

![배송지 제출 현황 알림](./docs/images/스크린샷%202026-11-13%20151546.png)

</details>

<details>
<summary>2차금·국내 배송 (4장)</summary>

**2차금 산정:** 공구장이 국제배송비와 주문별 국내배송비를 입력합니다.

![국제배송비 배분 방식과 주문별 2차금 산정 화면](./docs/images/스크린샷%202026-11-13%20151617.png)

**2차금 안내:** 참여자에게 확정된 금액과 입금 기한을 알립니다.

![확정된 2차금과 기한을 알리는 알림](./docs/images/스크린샷%202026-11-13%20151709.png)

**참여자 입금 신고:** 안내받은 2차금을 확인하고 입금 사실을 신고합니다.

![시연용 입금 계좌와 2차금 입금 신고 화면](./docs/images/스크린샷%202026-11-13%20151746.png)

**배송 처리:** 제출된 수령 정보에 따라 배송 상태를 관리합니다.

![시연용 수령 정보와 배송 상태 관리 화면](./docs/images/스크린샷%202026-11-13%20151901.png)

</details>

<details>
<summary>마이페이지·공지·문의 (4장)</summary>

**내 주문:** 참여한 공구와 주문 금액을 목록에서 확인합니다.

![참여한 공구와 주문 금액을 보여주는 내 주문 목록](./docs/images/스크린샷%202026-11-13%20152052.png)

**관심 활동:** 찜한 공구를 모아 확인합니다.

![찜한 공구 목록 화면](./docs/images/스크린샷%202026-11-13%20152142.png)

**공지사항:** 공구장이 참여자에게 전달할 공지를 작성합니다.

![공구장 공지사항 작성 화면](./docs/images/스크린샷%202026-11-13%20152001.png)

**1:1 문의:** 주문과 관련된 질문을 비공개로 등록합니다.

![주문 관련 비공개 문의 작성 화면](./docs/images/스크린샷%202026-11-13%20152426.png)

</details>

## 기술 스택과 구성

| 영역 | 사용 기술·역할 |
| --- | --- |
| 프런트엔드 | Next.js App Router, React 19, TypeScript, Tailwind CSS |
| 백엔드 | Java 17, Spring Boot 4.0.8, Spring MVC, Spring Security, Spring Data JPA |
| 데이터 | PostgreSQL, Flyway 마이그레이션, `NUMERIC`/`BigDecimal` 금액 |
| 파일 | 선택적 Supabase Storage 이미지 저장. 사용자 인증은 Supabase Auth가 아닌 Spring 세션 |
| 검증 | JUnit, MockMvc, Testcontainers PostgreSQL, 쿼리 실행 계획, 로컬 HTTP 벤치마크·k6 기록 |

```mermaid
flowchart LR
    browser[브라우저] -->|화면 요청| web[Vercel · Next.js]
    browser -->|API · 세션 쿠키 · CSRF| api[Render · Spring Boot]
    api -->|JPA · Flyway| db[(Supabase · PostgreSQL)]
    api -->|OAuth 2.0 로그인| oauth[카카오 · 네이버]
    api -.->|설정 시 이미지 업로드| storage[Supabase Storage]
```

인증은 Spring 세션 기반이며 Supabase Auth를 사용하지 않습니다. Storage 연결은 선택 사항입니다. DB·Storage 자격 증명은 백엔드 환경 변수로 관리합니다. 스키마 개요는 [데이터베이스 설계](./backend/docs/database-design.md)를 참고하세요.

### 핵심 거래 ERD

```mermaid
erDiagram
    users ||--o{ group_buys : leader_id
    users ||--o{ orders : participant_id
    users ||--o{ second_payments : participant_id
    group_buys ||--o{ products : group_buy_id
    group_buys ||--o{ orders : group_buy_id
    group_buys ||--o| group_buy_logistics : group_buy_id
    group_buys ||--o{ second_payment_batches : group_buy_id
    orders ||--o{ order_items : order_id
    orders ||--o{ order_inquiries : order_id
    users ||--o{ order_inquiries : answered_by
    products ||--o{ order_items : product_id
    orders ||--o| shipments : order_id
    second_payment_batches ||--o{ second_payments : batch_id
    orders ||--o{ second_payments : order_id
    orders ||--o| refund_requests : order_id

    users {
        UUID id PK
        VARCHAR status
    }
    group_buys {
        UUID id PK
        UUID leader_id FK
        VARCHAR status
    }
    products {
        UUID id PK
        UUID group_buy_id FK
        INTEGER stock_quantity
        INTEGER reserved_quantity
    }
    orders {
        UUID id PK
        UUID group_buy_id FK
        UUID participant_id FK
        VARCHAR status
    }
    order_items {
        UUID id PK
        UUID order_id FK
        UUID product_id FK
    }
    group_buy_logistics {
        UUID group_buy_id PK,FK
        VARCHAR status
    }
    shipments {
        UUID id PK
        UUID order_id FK
        VARCHAR status
    }
    second_payment_batches {
        UUID id PK
        UUID group_buy_id FK
        BOOLEAN current_batch
    }
    second_payments {
        UUID id PK
        UUID batch_id FK
        UUID order_id FK
        UUID participant_id FK
        VARCHAR status
    }
    refund_requests {
        UUID id PK
        UUID order_id FK
        VARCHAR status
    }
    order_inquiries {
        UUID id PK
        UUID order_id FK
        VARCHAR question_content
        UUID answered_by FK
        VARCHAR answer_content
        TIMESTAMPTZ answered_at
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
    }
```

실선 관계와 `FK` 표기는 Flyway의 실제 PostgreSQL 외래 키를 뜻합니다. `group_buy_logistics.group_buy_id`는 PK이자 FK이며, `shipments.order_id`와 `refund_requests.order_id`는 `UNIQUE`이므로 주문당 최대 한 행입니다. 각 주문은 공구·참여자에 속하고, 2차금 행은 배치·주문에 속합니다. `second_payments.participant_id`는 DB FK지만 JPA에서는 `User` 연관 객체 대신 UUID 필드로 보유합니다. 주문 항목의 상품이 그 주문과 **같은 공구**에 속하는지, 2차금의 배치와 주문이 **같은 공구**인지 등 교차 테이블 규칙은 이 FK들만으로 보장되지 않아 서비스에서 검증합니다. 1차금 확정은 별도 결제 행 대신 `orders.status`에 기록됩니다. `settlements`, `second_payment_adjustments`, 회원 인증·이미지·알림·후기 등의 부가 테이블과 생성·확인자 FK는 가독성을 위해 생략했습니다. 근거: [초기 스키마](./backend/src/main/resources/db/migration/V1__create_core_tables.sql), [환불](./backend/src/main/resources/db/migration/V9__manual_refunds.sql), [2차금](./backend/src/main/resources/db/migration/V11__inbound_and_second_payments.sql), [주문 문의](./backend/src/main/resources/db/migration/V16__order_private_inquiries.sql).

## 백엔드 문제 해결

### 동시 주문에서 재고 초과 예약 방지

주문 생성 시 공구 행을 `PESSIMISTIC_WRITE`로 잠그고 상품 행을 UUID 순서로 잠근 다음, 남은 수량을 확인해 예약량을 늘립니다. 주문·항목·배송 기본 행·재고 변경은 한 트랜잭션입니다. DB의 `0 <= reserved_quantity <= stock_quantity` 제약과 활성 주문의 유일성 제약도 중복·초과 예약을 방어합니다. 취소·만료·입금 확정은 주문 행 잠금과 상태 재검사로 경합을 처리하며 재고 반환은 한 번만 수행합니다. [설계](./backend/docs/database-design.md), [실제 PostgreSQL 경합 테스트](./backend/src/test/java/com/moagonggu/backend/order/PostgresSlotConcurrencyTests.java).

### 수동 입금·환불의 상태와 권한

1차금은 주문 시점 금액·계좌·기한을 보존하고 공구장만 확정합니다. 2차금은 `EXTERNAL_ORDERED → INTERNATIONAL_SHIPPING → ARRIVED` 이후 수령 정보를 받고, 국제배송비를 균등·수량 비례·수동으로 배분해 안내합니다. 참여자의 입금 신고와 공구장의 확인을 분리하고, 정정 배치도 이력으로 남깁니다. 환불은 참여자가 요청하고 공구장이 수령액 검토와 실제 이체 확인을 기록한 뒤 완료합니다. 완료 시 예약 재고를 해제하고 암호화된 환불 계좌 정보를 삭제합니다. 실제 송금은 호출하지 않습니다. [2차금 설계](./backend/docs/inbound-and-second-payment.md), [환불 설계](./docs/reorders-and-refunds.md).

세션 인증과 CSRF 검사 외에도 서비스에서 공구장·주문자 권한을 다시 검사합니다. 타인의 주문/환불 계좌 조회를 막고 공개 공구·프로필 응답에는 계좌와 배송지 등 비공개 정보를 넣지 않습니다. [인증·환경 구성](./docs/local-auth-runtime.md).

### 주문별 비공개 고객 문의

참여자는 본인 주문에 문의를 등록하고, 해당 주문의 참여자와 공구장만 주문 문의를 조회할 수 있습니다. 공구장 문의함은 본인 공구의 주문 문의만 보여주며 미답변 건수를 함께 제공합니다. 다른 회원의 접근은 리소스가 없는 것과 같은 `404`로 차단합니다. 등록·답변 요청은 로그인 세션과 CSRF 검사를 거치고, 서비스에서도 주문 참여자/공구장 소유권을 확인합니다.

처리 흐름은 **주문 상세에서 문의 등록 → 공구장에게 새 문의 인앱 알림 → 공구장이 주문 링크로 확인하고 답변 → 참여자에게 답변 알림**입니다. 알림은 이벤트 키로 중복 생성을 방지하고 각 문의 위치로 연결됩니다. 답변 시 `order_inquiries` 행을 비관적 쓰기 잠금으로 읽은 뒤 답변 여부를 다시 확인하므로 동시 답변 요청도 한 번만 처리하도록 설계했습니다. 문의와 답변은 같은 대화로 보존하고, 답변 전 문의의 작성자·내용과 답변 후 답변자·내용·시각을 기록합니다.

`order_inquiries`는 `id` 기본 키, `order_id` 주문 FK, 최대 3,000자의 `question_content`, 선택적인 `answered_by` 회원 FK·`answer_content`·`answered_at`, 생성·수정 시각으로 구성됩니다. 주문/작성 시각 인덱스와 미답변 행 부분 인덱스를 둡니다. 질문 내용은 비어 있지 않아야 하며 답변자·내용·시각은 전부 비어 있거나 유효한 답변으로 함께 저장되어야 합니다. 주문별 문의 기록·미답변 수·답변 알림을 처리하는 경험은 CRM의 일부 업무 흐름과 유사하지만, 범용 CRM이나 AI 상담 시스템은 아닙니다. 스키마 근거: [V16 문의 마이그레이션](./backend/src/main/resources/db/migration/V16__order_private_inquiries.sql).

### 검색과 인기순의 데이터 접근 개선

제목 부분 검색에는 PostgreSQL `pg_trgm` 기반 부분 GIN 인덱스를 적용했습니다. 로컬 Testcontainers의 합성 데이터(공구 5만 건, 검색 일치 500건)에서 `EXPLAIN (ANALYZE, BUFFERS)` 실행 시간 중앙값은 검색 첫 페이지 **13.539 → 0.753ms**, 총 건수 **13.251 → 0.581ms**였습니다. 각 쿼리는 워밍업 1회 뒤 3회 측정했으며, 이는 **DB 실행 시간이지 HTTP 응답 시간이 아닙니다.** 같은 실험의 참여자 주문 이력 조회는 **6.694 → 7.229ms**로 개선되지 않았습니다. [실험 조건·실행 계획](./backend/docs/postgres-query-performance.md).

인기순은 기존의 전체 후보 엔터티 적재·Java 정렬·500개 단위 집계를 PostgreSQL CTE 집계와 DB 페이지네이션으로 옮겼습니다. 점수는 찜 1건당 1점, 최근 7일 유효 신청 1건당 3점입니다. 로컬 HTTP 기록에서 공구 **1만 건** 기본 인기순 평균은 **522.67 → 76.60ms**, p95는 **566.74 → 90.32ms**였습니다. 반면 **100건**에서는 평균 **61.63 → 107.45ms**, p95 **74.12 → 226.32ms**로 악화됐습니다. 전후 각각 조건별 워밍업 10회·본 측정 30회이며, 기존 측정 환경·캐시 조건이 충분히 기록되지 않아 **코드 변경만의 인과 효과로 단정할 수 없습니다.** 모집 진행 상태 필터는 기존 Java 경로를 사용합니다. [측정표와 한계](./docs/step6-popularity-performance.md).

## 테스트와 측정 근거

- [주문·환불 Testcontainers 통합 테스트](./backend/src/test/java/com/moagonggu/backend/order/OrderRefundFlowPostgresTests.java): 폐기 가능한 PostgreSQL 16에 Flyway를 적용하고 실제 서비스·저장소를 연결해 공구 생성 → 주문 → 1차금 확정 → 국내 입고 → 2차금 요청·확정 → 환불 완료를 검증합니다. 상태·재고·권한·중복 요청·환불 계좌 삭제를 확인하며 외부 이미지·알림 호출은 목으로 대체합니다.
- [재고 경합 Testcontainers 테스트](./backend/src/test/java/com/moagonggu/backend/order/PostgresSlotConcurrencyTests.java): 한 슬롯을 두고 경쟁하는 주문, 동일 참여자 중복 요청, 만료와 새 주문, 확정과 만료 경합, 롤백을 검증합니다.
- [검색 실행 계획 테스트](./backend/src/test/java/com/moagonggu/backend/groupbuy/PostgresQueryPlanTests.java)와 [성능 기록](./backend/docs/postgres-query-performance.md): 인덱스 적용 전후의 동일 결과와 실행 계획을 비교합니다.
- [k6 로컬 부하 기록](./docs/step8-k6-load-test.md): 공개 목록 API를 1·5·10 VU에서 각 60초 측정했습니다. 기록된 수치와 k6 threshold 판정이 모순되어 종료 상태 확인 전에는 통과 근거로 사용하지 않습니다.

통합 테스트는 임시 컨테이너에만 연결합니다. 운영·개발 DB와 실제 결제·송금은 테스트 대상이 아닙니다.

### 이번 검증 실행 결과 (2026-11-27)

- `npm run test:frontend`: 최초 95개 중 91개 통과, 4개 실패. 테스트 harness의 상태 배열이 추가된 입력 필드와 맞지 않아 회원가입·공구 수정 렌더링이 예외를 냈고, 공구 상세 assertion은 현재 UI의 재고 문구와 달랐습니다. harness를 현재 상태 순서로 맞추고 실제 재고/입금 확정 표시를 검증하도록 고친 뒤 **95/95 통과**했습니다.
- Docker Desktop Linux 엔진 29.9.2에서 `backend/gradlew.bat test --rerun-tasks --no-daemon --console=plain`을 실행했습니다. JUnit XML 기준 **전체 277건, 통과 265건, 실패·오류 0건, 건너뜀 12건**이며 실행되지 않은 다른 백엔드 테스트는 없습니다. 건너뛴 12건은 `PostgresProcedureTests`의 별도 localhost 시험용 DB URL을 요구하는 선택 실행 테스트입니다.
- 운영 DB 접속 환경 변수와 `MOAGONGGU_TEST_PG_URL`을 비우고 실행했습니다. PostgreSQL 통합 테스트는 Testcontainers가 생성한 PostgreSQL 16 컨테이너의 URL·계정만 사용했습니다. `PostgresSlotConcurrencyTests`에서 빈 스키마에 Flyway **V1~V22를 실제 적용·검증**했고, 동시 주문·재고 경합과 주문·환불·2차금 흐름도 전체 테스트에 포함됐습니다. 운영 DB와 배포 환경에는 연결하지 않았습니다.
- 첫 전체 실행은 273건 중 실패 2건, 건너뜀 12건이었습니다. 검색 실행 계획 테스트가 V19 다음에 V20만 적용될 것으로 가정했지만 V21·V22까지 적용된 것이 첫 실패 원인이어서, 검색 인덱스 비교 구간을 V19→V20으로 고정했습니다. 재고 경합 테스트는 주문 서비스의 알림 서비스 테스트 빈이 없어 초기화에 실패해 알림 목을 추가했습니다. 두 테스트 재실행과 전체 회귀 재실행 모두 통과했으며 검증 조건은 제거하거나 약화하지 않았습니다.
- 과거 Gradle 캐시 JAR `AccessDeniedException`은 이번 전체 실행에서 재현되지 않았습니다. 캐시 권한 변경이나 삭제는 하지 않았습니다.

```powershell
Set-Location backend
$env:GRADLE_USER_HOME = "$env:TEMP\moagonggu-gradle-home"
.\gradlew.bat test --tests "com.moagonggu.backend.inquiry.InquiryServiceTests"
```

별도 홈은 Wrapper 배포본과 의존성을 다시 받을 수 있습니다. 운영 DB에 연결되지 않는 테스트부터 선택하고, 전역 캐시 파일을 삭제하거나 권한을 완화하지 마세요.

## 배포와 로컬 실행

- 프런트엔드: [moagonggu.vercel.app](https://moagonggu.vercel.app)
- 백엔드: [moagonggu.onrender.com](https://moagonggu.onrender.com)

Render 무료 서버는 유휴 상태에서 첫 요청에 기동 지연이 생길 수 있습니다. 두 주소의 현재 가동·기능 상태는 README 작성 시 별도로 확인하지 않았습니다.

로컬에서는 **별도 격리 PostgreSQL**을 준비하고, 먼저 백엔드를 실행합니다. Flyway가 시작 시 스키마를 적용하므로 접속 대상과 마이그레이션 권한을 확인하세요. V20 검색 인덱스에는 `pg_trgm` 생성 권한이 필요합니다. 예시는 실제 비밀번호를 포함하지 않습니다.

```powershell
Set-Location backend
$env:DB_URL = "jdbc:postgresql://localhost:5432/moagonggu_local"
$env:DB_USERNAME = "<local-db-user>"
$env:DB_PASSWORD = "<local-db-password>"
$env:APP_FRONTEND_URL = "http://localhost:3000"
$env:APP_BACKEND_URL = "http://localhost:8080"
.\gradlew.bat bootRun
```

다른 터미널에서 프런트엔드를 실행합니다.

```powershell
npm ci
$env:NEXT_PUBLIC_BACKEND_API_URL = "http://localhost:8080"
npm run dev
```

프런트는 `http://localhost:3000`, 백엔드는 `http://localhost:8080`을 사용합니다. `localhost`와 `127.0.0.1`을 섞으면 세션 쿠키 동작이 달라질 수 있습니다. OAuth 로그인에는 `KAKAO_CLIENT_ID`/`KAKAO_CLIENT_SECRET`, `NAVER_CLIENT_ID`/`NAVER_CLIENT_SECRET`이 필요합니다. 이미지 업로드는 `SUPABASE_URL`/`SUPABASE_STORAGE_SECRET`/`SUPABASE_STORAGE_BUCKET`을 설정했을 때만 사용 가능합니다. 수동 환불 계좌 암호화를 활성화하려면 별도 관리하는 `REFUNDS_ENABLED`, `REFUND_ACCOUNT_KEY_BASE64`, `REFUND_ACCOUNT_KEY_ID`가 필요합니다. 자세한 분리 실행 절차는 [로컬 통합 실행](./docs/local-integration-step43.md)과 [환경 변수 설명](./docs/local-auth-runtime.md)을 참고하세요. 비밀 값은 저장소에 기록하지 마세요.

## 한계와 보완 자료

- 자동 주문·결제·입금 확인·환불 송금·배송비 산출·택배사 추적은 제공하지 않습니다. 실제 거래와 배포 환경의 금융·운영 절차는 별도 검증이 필요합니다.
- 주문 이력 전체 조회와 일부 모집 진행 상태 필터는 대량 데이터에서 추가 최적화가 필요합니다. 인기순 100건 성능 회귀는 동일 환경 재측정이 필요합니다.
- 이번 포트폴리오 검증 작업에서 AI 코딩 도구는 코드 탐색, 테스트·문서 수정과 검증을 보조했습니다. 자동 생성 결과를 로컬 테스트로 확인했으며, 사람의 별도 코드 리뷰·승인 절차를 대체하지 않습니다. 서비스 런타임에 AI 기능은 없고, 이 README의 로컬 테스트 결과가 전체 배포·운영 환경 검증을 뜻하지 않습니다.
- 주문별 문의는 공구 안의 비공개 지원 흐름이며 고객·주문 통합 관리, 외부 고객 채널, 상담 자동화나 범용 CRM 기능은 제공하지 않습니다.
- **TODO:** ERD와 배포 구성도의 세부 버전, 역할별 시연 영상을 보강합니다.
