package com.moagonggu.backend.order;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyLogistics;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.LogisticsStatus;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.RecipientStatus;
import com.moagonggu.backend.domain.enums.ShipmentStatus;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyLogisticsRepository;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.RefundRequestRepository;
import com.moagonggu.backend.repository.SecondPaymentRepository;
import com.moagonggu.backend.repository.ShipmentRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class RecipientCollectionService {
    public record Row(UUID orderId, String participantNickname, RecipientStatus status,
        boolean submitted, boolean overdue, boolean reviewRequired, boolean lateSubmissionAllowed,
        int reminderCount, Instant lastRemindedAt, Instant submittedAt, Instant excludedAt,
        String exclusionReason, String deliveryMethod, String recipientName, String recipientPhone,
        String postalCode, String addressLine1, String addressLine2, String storeName, String storeAddress) {}
    public record View(Instant deadline, int targetCount, int submittedCount, int overdueCount,
        int excludedCount, List<Row> participants) {}

    private final GroupBuyRepository groups;
    private final GroupBuyOrderRepository orders;
    private final GroupBuyLogisticsRepository logistics;
    private final ShipmentRepository shipments;
    private final SecondPaymentRepository payments;
    private final RefundRequestRepository refunds;
    private final CurrentUserResolver users;
    private final MemberNotificationService notifications;

    public RecipientCollectionService(GroupBuyRepository groups, GroupBuyOrderRepository orders,
        GroupBuyLogisticsRepository logistics, ShipmentRepository shipments, SecondPaymentRepository payments,
        RefundRequestRepository refunds, CurrentUserResolver users, MemberNotificationService notifications) {
        this.groups = groups; this.orders = orders; this.logistics = logistics; this.shipments = shipments;
        this.payments = payments; this.refunds = refunds; this.users = users; this.notifications = notifications;
    }

    public View host(UUID groupId, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        GroupBuy group = requireLeader(groupId, leader);
        GroupBuyLogistics flow = logistics.findByGroupBuyId(groupId).orElse(null);
        Instant deadline = flow == null ? null : flow.getRecipientDeadline();
        Instant now = Instant.now();
        List<Row> rows = orders.findByGroupBuy_IdOrderByCreatedAtDesc(groupId).stream()
            .filter(order -> order.getStatus() == OrderStatus.CONFIRMED)
            .map(order -> row(order, shipments.findByOrder_Id(order.getId()).orElse(null), deadline, now)).toList();
        int submitted = (int) rows.stream().filter(Row::submitted).count();
        int overdue = (int) rows.stream().filter(Row::overdue).count();
        int excluded = (int) rows.stream().filter(row -> row.status() == RecipientStatus.SETTLEMENT_EXCLUDED).count();
        return new View(deadline, rows.size(), submitted, overdue, excluded, rows);
    }

    @Transactional
    public View setDeadline(UUID groupId, Instant deadline, Authentication authentication) {
        if (deadline == null || !deadline.isAfter(Instant.now())) bad("배송지 제출 기한은 현재 이후여야 합니다.");
        User leader = users.requireConfigured(authentication);
        GroupBuy group = requireLeader(groupId, leader);
        GroupBuyLogistics flow = logistics.lockByGroupBuyId(groupId).orElse(null);
        if (flow == null || flow.getStatus() != LogisticsStatus.ARRIVED) conflict("국내 입고 완료 후 기한을 설정할 수 있습니다.");
        flow.setRecipientDeadline(deadline);
        return host(groupId, authentication);
    }

    @Transactional
    public View remind(UUID groupId, UUID orderId, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        requireLeader(groupId, leader);
        GroupBuyOrder order = orders.lockById(orderId).orElseThrow(() -> notFound());
        if (!order.getGroupBuy().getId().equals(groupId) || order.getStatus() != OrderStatus.CONFIRMED) throw notFound();
        Shipment shipment = shipments.findByOrder_Id(orderId).orElseThrow(() -> conflictEx("배송지 수집 대상이 아닙니다."));
        if (shipment.hasValidRecipient()) conflict("이미 배송지를 제출한 참여자입니다.");
        Instant now = Instant.now();
        if (shipment.getLastRemindedAt() != null && Duration.between(shipment.getLastRemindedAt(), now).toHours() < 6) {
            conflict("재촉 알림은 참여자별 6시간에 한 번만 보낼 수 있습니다.");
        }
        shipment.remind(now);
        notifications.notifyOnce(order.getParticipant(), "recipient-reminder:" + orderId + ":" + shipment.getReminderCount(),
            "배송지 제출 요청", "사이트 내부 알림입니다. 배송지 제출 기한과 입력 상태를 확인해 주세요.",
            "/mypage/orders/" + orderId);
        return host(groupId, authentication);
    }

    @Transactional
    public View remindAll(UUID groupId, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        requireLeader(groupId, leader);
        Instant now = Instant.now();
        for (GroupBuyOrder order : orders.findByGroupBuy_IdOrderByCreatedAtDesc(groupId)) {
            if (order.getStatus() != OrderStatus.CONFIRMED) continue;
            Shipment shipment = shipments.findByOrder_Id(order.getId()).orElse(null);
            if (shipment == null || shipment.hasValidRecipient()) continue;
            if (shipment.getLastRemindedAt() != null && Duration.between(shipment.getLastRemindedAt(), now).toHours() < 6) continue;
            shipment.remind(now);
            notifications.notifyOnce(order.getParticipant(), "recipient-reminder:" + order.getId() + ":" + shipment.getReminderCount(),
                "배송지 제출 요청", "사이트 내부 알림입니다. 배송지 제출 기한과 입력 상태를 확인해 주세요.",
                "/mypage/orders/" + order.getId());
        }
        return host(groupId, authentication);
    }

    @Transactional
    public View exclude(UUID groupId, UUID orderId, String reason, Authentication authentication) {
        if (reason == null || reason.isBlank() || reason.strip().length() > 500) bad("정산 제외 사유를 입력해 주세요.");
        User leader = users.requireConfigured(authentication);
        requireLeader(groupId, leader);
        GroupBuyLogistics flow = logistics.findByGroupBuyId(groupId).orElse(null);
        if (flow == null || flow.getRecipientDeadline() == null || Instant.now().isBefore(flow.getRecipientDeadline())) {
            conflict("배송지 제출 기한이 지난 후에만 정산에서 제외할 수 있습니다.");
        }
        GroupBuyOrder order = orders.lockById(orderId).orElseThrow(() -> notFound());
        if (!order.getGroupBuy().getId().equals(groupId) || order.getStatus() != OrderStatus.CONFIRMED) throw notFound();
        Shipment shipment = shipments.findByOrder_Id(orderId).orElseThrow(() -> conflictEx("배송지 수집 대상이 아닙니다."));
        if (shipment.hasValidRecipient()) conflict("배송지를 제출한 주문은 미제출 사유로 제외할 수 없습니다.");
        if (shipment.getShippedAt() != null || shipment.getStatus() == ShipmentStatus.SHIPPED
            || shipment.getStatus() == ShipmentStatus.IN_TRANSIT || shipment.getStatus() == ShipmentStatus.DELIVERED) {
            conflict("이미 발송된 주문은 정산 제외 상태로 바꿀 수 없습니다.");
        }
        if (payments.findFirstByOrder_IdAndBatch_CurrentBatchTrue(orderId).isPresent()) {
            conflict("이미 확정된 정산 내역은 변경하지 않습니다.");
        }
        shipment.excludeFromSettlement(leader.getId(), reason.strip(), Instant.now());
        return host(groupId, authentication);
    }

    @Transactional
    public View allow(UUID groupId, UUID orderId, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        requireLeader(groupId, leader);
        GroupBuyOrder order = orders.lockById(orderId).orElseThrow(() -> notFound());
        if (!order.getGroupBuy().getId().equals(groupId)) throw notFound();
        Shipment shipment = shipments.findByOrder_Id(orderId).orElseThrow(() -> notFound());
        if (payments.findFirstByOrder_IdAndBatch_CurrentBatchTrue(orderId).isPresent() || shipment.getShippedAt() != null) {
            conflict("정산 또는 발송이 시작된 주문은 제출 상태를 되돌릴 수 없습니다.");
        }
        shipment.allowLateSubmission();
        return host(groupId, authentication);
    }

    private Row row(GroupBuyOrder order, Shipment shipment, Instant deadline, Instant now) {
        boolean submitted = shipment != null && shipment.hasValidRecipient();
        boolean overdue = !submitted && deadline != null && !now.isBefore(deadline);
        RecipientStatus status = shipment == null ? (overdue ? RecipientStatus.OVERDUE : RecipientStatus.WAITING)
            : shipment.getRecipientStatus() == RecipientStatus.WAITING && overdue ? RecipientStatus.OVERDUE : shipment.getRecipientStatus();
        return new Row(order.getId(), order.getParticipant().getDisplayName(), status, submitted, overdue,
            shipment != null && shipment.isRecipientReviewRequired(), shipment != null && shipment.isLateSubmissionAllowed(),
            shipment == null ? 0 : shipment.getReminderCount(), shipment == null ? null : shipment.getLastRemindedAt(),
            shipment == null ? null : shipment.getRecipientSubmittedAt(), shipment == null ? null : shipment.getSettlementExcludedAt(),
            shipment == null ? null : shipment.getSettlementExclusionReason(),
            shipment == null || shipment.getDeliveryMethod() == null ? null : shipment.getDeliveryMethod().name(),
            shipment == null ? null : shipment.getRecipientName(), shipment == null ? null : shipment.getRecipientPhone(),
            shipment == null ? null : shipment.getPostalCode(), shipment == null ? null : shipment.getAddressLine1(),
            shipment == null ? null : shipment.getAddressLine2(), shipment == null ? null : shipment.getStoreName(),
            shipment == null ? null : shipment.getStoreAddress());
    }

    private GroupBuy requireLeader(UUID groupId, User leader) {
        GroupBuy group = groups.findByIdAndDeletedAtIsNull(groupId).orElseThrow(() -> notFound());
        if (!group.getLeader().getId().equals(leader.getId())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return group;
    }
    private ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }
    private ResponseStatusException conflictEx(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
    private void conflict(String message) { throw conflictEx(message); }
    private void bad(String message) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
