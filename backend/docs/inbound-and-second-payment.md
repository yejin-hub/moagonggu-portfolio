# 국내 입고 및 2차금 정산

## 처리 흐름과 상태

1차금 주문 단계에서는 상품 금액만 주문하며 수령 정보는 저장하지 않습니다. 1차금 입금 확인(`orders.status = CONFIRMED`)과 모집 종료는 별개입니다. 공구장은 자신이 개설한 공구의 물류 단계를 차례로 기록합니다.

`NOT_STARTED → EXTERNAL_ORDERED → INTERNATIONAL_SHIPPING → ARRIVED`

역방향 변경, 단계 건너뛰기, 입고 완료 이후 되돌리기는 허용하지 않습니다. `ARRIVED` 처리 시각과 공구장 ID를 기록합니다. 이 확인은 실제 상품 입고를 확인한 공구장의 수동 처리이며 외부 물류 API와 연동되지 않습니다.

국내 입고 후 참여자는 본인 주문 상세에서 일반 택배(`HOME`), CU 알뜰택배(`CU_HALF`), GS25 반값택배(`GS_HALF`) 중 하나와 받는 분·연락처·주소 또는 점포 정보를 제출합니다. 2차금 배치가 발행되기 전까지는 다시 수정할 수 있습니다. 정산 대상 전원의 유효한 수령 정보가 제출된 뒤 공구장이 국제배송비 총액과 배분 방식, 주문별 국내 배송비·추가 비용, 입금 기한을 입력해 안내를 확정합니다.

국제배송비 배분은 균등(`EQUAL`), 주문 수량 비례(`QUANTITY_WEIGHTED`), 수동(`MANUAL`) 중 하나입니다. 원 단위 정수 계산 후 남는 1원은 주문 UUID 오름차순으로 하나씩 배분하며, 수동 배분은 대상 주문과 금액 합계가 총 국제배송비와 정확히 일치해야 합니다. 주문별 청구액은 국제배송비 분담 + 국내배송비 + 추가 비용입니다. 합계가 0원인 청구는 `NO_PAYMENT`로 표시되어 추가 입금·별도 입금 확인 없이 배송 게이트를 충족합니다.

## 주문·환불·배송 관계

- 정산 대상은 1차금 확인 완료 주문 중 취소되지 않고 환불 요청·검토·완료 상태가 아닌 주문입니다.
- 주문 상태, 환불 상태, 물류 단계, 배송 상태는 각각 별도로 저장합니다. 모집 종료 여부는 수령 정보 제출이나 정산·배송 조건으로 사용하지 않습니다.
- 2차금 입금 확인은 공구장이 은행 내역을 확인한 뒤 수동으로 처리합니다. 기한 초과는 상태 표시일 뿐 주문을 자동 취소하거나 예약 재고를 해제하지 않습니다. 실제 입금이 기한 후 확인되면 공구장이 은행 내역을 확인한 후 수동 확인할 수 있습니다.
- 현재 2차금 청구는 `PENDING`, `CONFIRMED`, `NO_PAYMENT`로 구분하며, 참여자 입금 신고는 `payment_reported_at`/`payment_reported_by`로 별도 기록합니다. 신고는 실제 입금 확인이 아니며 `PENDING`을 유지합니다. 중복 신고는 최초 시각만 유지하는 멱등 처리이고 신고 취소는 제공하지 않습니다. 기한이 지났더라도 실제 송금 후 신고할 수 있으며, 공구장은 은행 내역을 확인한 뒤에만 `CONFIRMED`로 처리합니다.
- 정정 배치는 이전 배치와 입금 기록을 보존합니다. 기존 `CONFIRMED`/`NO_PAYMENT` 금액과 세부 비용은 정정 배치에서도 동일해야 하며, 이미 확인한 금액을 바꾸려 하면 서버가 거부합니다. 누락 주문을 보완할 때는 해당 주문을 포함해 정정 배치를 만들고, 수동 배분 등으로 이미 확정된 참여자 금액을 그대로 유지해야 중복 청구를 막을 수 있습니다. 기존 정산의 입금 신고는 금액이 같을 때만 이어지고, 금액이 바뀐 `PENDING` 신고는 새 금액 확인을 위해 초기화됩니다.
- 배송 준비(`preparing_at`) 기록만 있는 `PREPARING` 주문은 발송 완료로 간주하지 않습니다. 신규 정산 제외는 실제 발송 시각 또는 `SHIPPED`/`IN_TRANSIT`/`DELIVERED`/`RETURNED` 상태를 기준으로 합니다. 이미 2차금 배치에 포함된 미발송·미환불 주문은 정정 때 유지되며, 이미 발송된 기존 배치 주문도 기확정 금액을 바꾸지 않는 경우에만 이력을 보존합니다. 호스트 목록에는 입금 미확인, 수령 정보 미제출, 발송됨, 취소·환불 등 제외 사유가 표시됩니다.
- 환불 `REQUESTED`, `REVIEWING`, `COMPLETED` 주문의 2차금은 참여자 화면에서 숨기며, 공구장의 입금 확인과 새 배송 시작도 거부합니다. `REJECTED` 환불은 차단하지 않습니다.
- 사이트 내부 알림은 `member_notifications`에 사용자별로 저장하고, 각 상태 전이와 같은 DB 트랜잭션에서 기록합니다. 알림 `event_key` UNIQUE 제약과 상태 전이 잠금으로 중복 생성을 막습니다. 알림에는 계좌번호나 주소를 넣지 않고, 계정 본인만 조회·읽음 처리할 수 있습니다. 외부 이메일·SMS·카카오 알림톡·웹 푸시는 전송하지 않습니다.
- 기존 환불 정책은 변경하지 않았습니다. 발송 전 취소·환불은 기존 서비스 검증을 따르며, 이미 발송·완료된 주문은 기존 환불/취소 정책에 따라 처리됩니다. 배송 후 반품·교환·반송 관리와 환불 송금 자동화는 포함하지 않습니다.
- 기존 수동 배송 흐름은 별도로 유지합니다. 배송 중 송장 정정과 배송 완료 처리는 이미 발송된 데이터의 유효한 배송 기록을 전제로 하고, 주문 상태를 배송 상태에 맞춰 자동 변경하지 않습니다.

## DB와 감사 이력

V11은 기존 `shipments`를 재사용하고 1차금 배송지 컬럼을 nullable로 변경합니다. `delivery_method` 및 편의점 점포 정보를 추가하고 선택 방법별 목적지 CHECK 제약을 둡니다. 기존 V1~V10은 수정하지 않습니다.

| 테이블 | 주요 내용 |
| --- | --- |
| `shipments` | 주문당 UNIQUE 한 행, 선택 배송 방법, 수령 정보, 배송 상태, 택배사·송장번호 및 단계 시각 |
| `group_buy_logistics` | 공구당 한 행, 물류 단계, 국내 입고 시각·확인자 |
| `second_payment_batches` | 공구별 현재 정산 배치, 분담 방식·총액·참여자 수, 계좌 스냅샷·기한, 정정 사유 및 이전 배치 참조 |
| `second_payments` | 주문·배치별 국제 분담액, 국내 배송비, 추가비용 합계, 입금 상태, 참여자 신고자·시각 및 공구장 확인자·시각 |
| `second_payment_adjustments` | 각 주문별 추가 비용 항목·설명 |
| `member_notifications` | 알림 수신자, 민감정보를 포함하지 않는 제목·내용, 내부 경로, 생성·읽음 시각 및 중복 방지 키 |

`second_payment_batches`는 공구당 현재 배치 부분 UNIQUE 인덱스를 가집니다. 정정 때 이전 배치를 삭제하지 않고 `current_batch = false`로 보존한 뒤 새 배치와 청구를 생성합니다. 주문별 배치 청구는 `(batch_id, order_id)` UNIQUE입니다. 데이터 변경은 트랜잭션으로 수행하며 공구/주문 비관적 잠금과 이 제약으로 동시 요청 및 중복 생성을 제한합니다. 금액은 원 단위 `BIGINT`와 CHECK 제약으로 보존하며 0원 전용 상태를 검증합니다.

## API 및 권한

세션 인증과 기존 CSRF 정책을 유지합니다. ID는 URL에서만 받고 요청 본문에서 사용자·공구장 ID를 받아 권한을 판단하지 않습니다. 참여자 주문 조회는 소유자 기준으로 제한하고 타인의 주문은 404로 숨깁니다. 공구장 API는 해당 공구의 실제 리더인지 서버에서 검증합니다.

| 메서드 및 경로 | 용도·권한 |
| --- | --- |
| `GET /api/me/orders/{orderId}/second-payment` | 본인 주문의 물류 상태, 본인 수령 정보 및 현재 2차금 안내 조회 |
| `PUT /api/me/orders/{orderId}/recipient` | 국내 입고 후 본인 수령 정보 제출·수정 (2차금 배치 발행 전) |
| `GET /api/me/group-buys/{groupBuyId}/second-payments` | 공구장 물류 단계, 정산 대상·현재 청구 목록과 수령 정보 조회 |
| `PATCH /api/me/group-buys/{groupBuyId}/logistics` | 해당 공구장만 다음 물류 단계 수동 변경 |
| `POST /api/me/group-buys/{groupBuyId}/second-payments` | 정산 배치 생성 또는 사유가 기록된 정정 배치 생성 |
| `POST /api/me/orders/{orderId}/second-payment/confirm-payment` | 해당 공구장이 은행 내역 확인 후 입금 완료 기록 |
| `POST /api/me/orders/{orderId}/second-payment/report` | 해당 참여자가 본인 2차금 입금 신고 (실제 입금 확인 아님) |
| `GET /api/me/notifications` | 로그인 사용자 알림 목록 및 읽지 않은 개수 |
| `PATCH /api/me/notifications/{notificationId}/read` | 본인 알림 읽음 처리 |
| `PATCH /api/me/notifications/read-all` | 본인 알림 전체 읽음 처리 |
| `GET /api/me/group-buys/{groupId}/shipments` 등 | 수동 배송 API. 국내 입고·수령정보·2차금 게이트는 [수동 배송 관리](./manual-shipments.md) 참고 |

## 브라우저 수동 확인

1. 운영 DB가 아닌 격리된 로컬 PostgreSQL 테스트 DB를 준비하고 V1부터 V12까지 Flyway 적용 결과를 확인합니다. 애플리케이션 시작이 마이그레이션을 적용할 수 있으므로 운영/공유 DB를 대상으로 테스트하지 않습니다.
2. 참여자 계정으로 1차금 주문을 생성합니다. 주문 요청과 상세 응답에 배송지가 포함되지 않고, 입금 대기 상태에서 수령 정보 양식이 노출되지 않는지 확인합니다.
3. 공구장 계정에서 은행 내역 확인 후 1차금 입금을 처리합니다. 모집 기간 종료와 독립적으로 물류 단계가 표시되는지, 각 단계를 순서대로만 진행할 수 있는지 확인합니다.
4. 국내 입고 전에는 참여자 주문 상세에서 수령 정보를 제출할 수 없는지 확인합니다. 국내 입고 후에는 일반 택배와 CU/GS 점포 정보를 각각 저장하고 새로고침 후 유지되는지 확인합니다.
5. 정산 대상이 5명일 때 국제배송비 60,000원을 균등 배분하면 각 12,000원인지 확인합니다. 3명 10,001원 균등 배분 시 합계가 10,001원으로 보존되는지 확인하고 수량비례/수동 배분과 주문별 국내 배송비·추가 비용도 확인합니다.
6. 정산 금액이 0원인 대상은 `NO_PAYMENT`/추가 입금 없음으로 보이는지, 양수 금액은 계좌 스냅샷·기한과 함께 보이는지 확인합니다. 기한 초과 뒤에도 주문 자동 취소나 재고 해제가 일어나지 않는지 확인합니다.
7. 참여자 계정의 `입금했어요`를 눌러도 상태가 입금 대기로 남고 공구장에게 입금 신고 알림이 오는지 확인합니다. 은행 계좌에서 실제 2차금 입금을 확인한 뒤 공구장이 입금 확정하고 참여자 알림이 생성되는지 확인합니다. 신고는 취소할 수 없고 중복 신고는 최초 시각을 유지하며, 기한이 지난 신고도 허용됩니다.
8. 기존 배치 정정에는 사유가 필수인지, 정정 후에도 이전 배치·입금 이력이 삭제되지 않는지 확인합니다. 취소, 환불 요청·검토·완료 주문은 정산 대상/배송 게이트에서 제외되는지 확인합니다.
9. 배송 준비·발송·완료는 1차금 입금 확인, 국내 입고, 유효 수령 정보, 2차금 완료 또는 0원 조건을 모두 충족해야 가능하며, 첫 발송만 참여자 알림을 만들고 송장 수정은 중복 발송 알림을 만들지 않는지 확인합니다. 다른 참여자/공구장 계정에서는 조회·수정할 수 없는지 확인하고, 브라우저 개발자 도구에서 CSRF 없는 변경 요청도 거부되는지 확인합니다.

택배사 추적, 편의점 점포 검색 및 해외 물류 시스템 API는 연동하지 않았습니다. 검증된 공식 API 계약·자격 증명과 장애/재시도/개인정보 처리 기준 없이 임의의 조회 URL이나 외부 조회를 노출하지 않습니다. 추후 공식 계약과 개인정보 보안 검토가 완료된 경우에만 각 사업자별 추적·점포 검색을 별도 연동할 수 있습니다.

공식 택배 조회 사이트 링크는 택배사별 공식 URL 형식 검증 전까지 제공하지 않습니다. 참여자가 주문 상세에서 운송장번호를 복사할 수 있습니다.

## 기존 데이터 진단 (조회 전용)

아래 쿼리는 실제 운영 DB에서 실행하지 않았습니다. 데이터베이스 연결 대상이 맞는지 별도로 확인하고, 우선 조회만 수행합니다. Flyway 이력 테이블이 존재하는지 먼저 조회합니다.

```sql
SELECT to_regclass('public.flyway_schema_history') AS flyway_history_table;

SELECT version, description, success, installed_on
FROM flyway_schema_history
WHERE version IN ('10', '11', '12')
ORDER BY installed_rank;
```

개별 주문은 파라미터 `:order_id`를 승인된 조회 도구에서 지정해 확인합니다. 배송 주소 전체는 출력하지 않고 유효성만 요약합니다.

```sql
SELECT o.id AS order_id,
       o.status AS order_status,
       l.status AS logistics_status,
       s.status AS shipment_status,
       s.preparing_at,
       s.shipped_at,
       s.delivered_at,
       (s.recipient_name IS NOT NULL AND s.recipient_phone IS NOT NULL
        AND ((s.delivery_method = 'HOME' OR s.delivery_method IS NULL)
             AND s.postal_code IS NOT NULL AND s.address_line1 IS NOT NULL
             OR s.delivery_method IN ('CU_HALF', 'GS_HALF')
             AND s.store_name IS NOT NULL AND s.store_address IS NOT NULL)) AS recipient_looks_valid,
       current_batch.id AS current_batch_id,
       payment.status AS second_payment_status,
       payment.payment_reported_at,
       payment.confirmed_at,
       rr.status AS refund_status
FROM orders o
LEFT JOIN shipments s ON s.order_id = o.id
LEFT JOIN group_buy_logistics l ON l.group_buy_id = o.group_buy_id
LEFT JOIN second_payment_batches current_batch
       ON current_batch.group_buy_id = o.group_buy_id AND current_batch.current_batch
LEFT JOIN second_payments payment
       ON payment.order_id = o.id AND payment.batch_id = current_batch.id
LEFT JOIN refund_requests rr ON rr.order_id = o.id
WHERE o.id = :order_id;
```

`preparing_at`만 값이 있고 `shipped_at`이 NULL이며 배송 상태가 `PREPARING`이면 준비 등록만 된 주문으로 취급합니다. 본 구현은 이 상태를 입금 누락/발송 완료로 간주하지 않으며, 기존 배송지 필드는 유지하고 참여자 화면에서 확인·수정하게 합니다. 특정 운영 주문 데이터는 확인하지 않았으므로 일괄 복구 SQL은 제공하거나 실행하지 않습니다. 해당 주문의 조회 결과와 소유권을 먼저 확인한 뒤 필요한 단건 조치를 별도로 승인해야 합니다.

V12는 서버 시작 시 Flyway가 자동 적용할 수 있습니다. 운영 또는 공유 DB에서 애플리케이션을 실행하기 전에는 V12 검토, 격리 테스트 DB 적용, 백업 및 배포 승인이 필요합니다. V1~V11은 수정하지 않았으며 이번 작업은 운영 DB에 접속하거나 SQL을 실행하지 않았습니다.
