package com.moagonggu.backend.order;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyLogistics;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.OrderItem;
import com.moagonggu.backend.domain.RefundRequest;
import com.moagonggu.backend.domain.SecondPayment;
import com.moagonggu.backend.domain.SecondPaymentAdjustment;
import com.moagonggu.backend.domain.SecondPaymentBatch;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.AllocationMethod;
import com.moagonggu.backend.domain.enums.DeliveryMethod;
import com.moagonggu.backend.domain.enums.LogisticsStatus;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.SecondPaymentStatus;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyLogisticsRepository;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.OrderItemRepository;
import com.moagonggu.backend.repository.RefundRequestRepository;
import com.moagonggu.backend.repository.SecondPaymentAdjustmentRepository;
import com.moagonggu.backend.repository.SecondPaymentBatchRepository;
import com.moagonggu.backend.repository.SecondPaymentRepository;
import com.moagonggu.backend.repository.ShipmentRepository;
import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class SecondPaymentService {
    private static final long MAX_WON = 9_999_999_999L;
    private static final List<RefundRequest.Status> BLOCKING_REFUNDS =
        List.of(RefundRequest.Status.REQUESTED, RefundRequest.Status.REVIEWING, RefundRequest.Status.COMPLETED);

    public record RecipientRequest(
        DeliveryMethod deliveryMethod,
        String recipientName,
        String recipientPhone,
        String postalCode,
        String addressLine1,
        String addressLine2,
        String storeName,
        String storeAddress,
        String storeId
    ) {}
    public record AdjustmentRequest(String label, long amount, String description) {}
    public record OrderCost(UUID orderId, long domesticFee, List<AdjustmentRequest> adjustments) {}
    public record Allocation(UUID orderId, long amount) {}
    public record PublishRequest(
        long internationalTotal,
        AllocationMethod allocationMethod,
        List<Allocation> manualAllocations,
        List<OrderCost> orderCosts,
        int paymentHours,
        String correctionReason
    ) {}
    public record LogisticsView(LogisticsStatus status, Instant arrivedAt, UUID arrivedBy, Instant recipientDeadline) {}
    public record AdjustmentView(String label, long amount, String description) {}
    public record RecipientView(
        DeliveryMethod deliveryMethod, String recipientName, String recipientPhone, String postalCode,
        String addressLine1, String addressLine2, String storeName, String storeAddress, String storeId
    ) {}
    public record PaymentView(
        UUID orderId, UUID batchId, OrderStatus orderStatus, String participantNickname,
        long totalQuantity,
        DeliveryMethod deliveryMethod, String recipientName, String recipientPhone, String postalCode,
        String addressLine1, String addressLine2, String storeName, String storeAddress, String storeId,
        long internationalTotal, int participantCount, AllocationMethod allocationMethod,
        long internationalShare, long domesticFee, long additionalFee, long totalAmount,
        SecondPaymentStatus status, Instant paymentDeadline, String bankName, String bankAccount,
        String bankHolder, Instant confirmedAt, Instant paymentReportedAt, Instant shippedAt, Instant deliveredAt,
        List<AdjustmentView> adjustments, boolean overdue, boolean billingEligible, boolean eligible,
        String exclusionReason
    ) {}
    public record ParticipantView(
        LogisticsView logistics, RecipientView recipient, PaymentView payment,
        boolean refundBlocked, OrderStatus orderStatus, boolean recipientSubmissionAllowed
    ) {}
    public record HostView(LogisticsView logistics, List<PaymentView> payments, int eligibleParticipants,
        Long internationalTotal, AllocationMethod allocationMethod, UUID currentBatchId) {}

    private final GroupBuyRepository groups;
    private final GroupBuyOrderRepository orders;
    private final OrderItemRepository orderItems;
    private final ShipmentRepository shipments;
    private final RefundRequestRepository refunds;
    private final GroupBuyLogisticsRepository logistics;
    private final SecondPaymentBatchRepository batches;
    private final SecondPaymentRepository payments;
    private final SecondPaymentAdjustmentRepository adjustments;
    private final CurrentUserResolver users;
    private final MemberNotificationService notifications;

    public SecondPaymentService(GroupBuyRepository groups, GroupBuyOrderRepository orders, OrderItemRepository orderItems,
        ShipmentRepository shipments, RefundRequestRepository refunds, GroupBuyLogisticsRepository logistics,
        SecondPaymentBatchRepository batches, SecondPaymentRepository payments,
        SecondPaymentAdjustmentRepository adjustments, CurrentUserResolver users,
        MemberNotificationService notifications) {
        this.groups = groups;
        this.orders = orders;
        this.orderItems = orderItems;
        this.shipments = shipments;
        this.refunds = refunds;
        this.logistics = logistics;
        this.batches = batches;
        this.payments = payments;
        this.adjustments = adjustments;
        this.users = users;
        this.notifications = notifications;
    }

    public ParticipantView participant(UUID orderId, Authentication authentication) {
        User participant = users.requireConfigured(authentication);
        GroupBuyOrder order = orders.findByIdAndParticipant_Id(orderId, participant.getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        GroupBuyLogistics groupLogistics = logistics.findByGroupBuyId(order.getGroupBuy().getId()).orElse(null);
        Shipment shipment = shipments.findByOrder_Id(orderId).orElse(null);
        SecondPayment payment = payments.findFirstByOrder_IdAndBatch_CurrentBatchTrue(orderId).orElse(null);
        boolean refundBlocked = refunds.existsByOrder_IdAndStatusIn(orderId, BLOCKING_REFUNDS);
        return new ParticipantView(logisticsView(groupLogistics), recipientView(shipment),
            payment == null || refundBlocked || order.getStatus() != OrderStatus.CONFIRMED
                ? null : paymentView(payment, true),
            refundBlocked, order.getStatus(), groupLogistics != null && groupLogistics.getStatus() == LogisticsStatus.ARRIVED
                && (groupLogistics.getRecipientDeadline() == null || Instant.now().isBefore(groupLogistics.getRecipientDeadline())
                    || shipment != null && shipment.isLateSubmissionAllowed()));
    }

    public HostView host(UUID groupBuyId, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        GroupBuy group = requireLeaderGroup(groupBuyId, leader);
        GroupBuyLogistics groupLogistics = logistics.findByGroupBuyId(groupBuyId).orElse(null);
        SecondPaymentBatch batch = batches.findFirstByGroupBuy_IdAndCurrentBatchTrue(groupBuyId).orElse(null);
        List<SecondPayment> batchPayments = batch == null ? List.of()
            : payments.findByBatch_IdOrderByOrder_IdAsc(batch.getId());
        Set<UUID> batchOrderIds = batchPayments.stream().map(payment -> payment.getOrder().getId())
            .collect(java.util.stream.Collectors.toSet());
        List<GroupBuyOrder> allOrders = orders.findByGroupBuy_IdOrderByCreatedAtDesc(groupBuyId);
        List<GroupBuyOrder> eligible = eligibleOrders(allOrders, batchOrderIds);
        Map<UUID, SecondPayment> existingPayments = batchPayments.stream().collect(
            java.util.stream.Collectors.toMap(payment -> payment.getOrder().getId(), payment -> payment));
        List<PaymentView> rows = allOrders.stream()
            .filter(order -> order.getStatus() == OrderStatus.CONFIRMED || batchOrderIds.contains(order.getId()))
            .sorted(Comparator.comparing(GroupBuyOrder::getId))
            .map(order -> {
            SecondPayment existing = existingPayments.get(order.getId());
            return existing == null ? unpublishedView(order, batchOrderIds) : paymentView(existing, true);
        }).toList();
        return new HostView(logisticsView(groupLogistics), rows, eligible.size(),
            batch == null ? null : batch.getInternationalTotal(),
            batch == null ? null : batch.getAllocationMethod(), batch == null ? null : batch.getId());
    }

    @Transactional
    public LogisticsView advanceLogistics(UUID groupBuyId, LogisticsStatus next, Authentication authentication) {
        if (next == null) throw invalid("물류 상태를 선택해 주세요.");
        User leader = users.requireConfigured(authentication);
        GroupBuy group = groups.lockActiveById(groupBuyId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구를 찾을 수 없습니다."));
        requireLeader(group, leader);
        GroupBuyLogistics current = logistics.lockByGroupBuyId(groupBuyId).orElse(null);
        if (current == null) {
            current = logistics.save(new GroupBuyLogistics(group));
        }
        if (current.getStatus() == LogisticsStatus.ARRIVED) {
            throw conflict("국내 입고 완료 이후에는 공구 진행 상태를 되돌릴 수 없습니다.");
        }
        try {
            current.advance(next, leader.getId(), Instant.now());
        } catch (IllegalStateException failure) {
            throw conflict("공구 물류 상태는 한 단계씩 순서대로 변경해야 합니다.");
        }
        if (next == LogisticsStatus.ARRIVED) {
            for (GroupBuyOrder order : orders.findByGroupBuy_IdOrderByCreatedAtDesc(groupBuyId)) {
                if (order.getStatus() == OrderStatus.CONFIRMED
                    && !refunds.existsByOrder_IdAndStatusIn(order.getId(), BLOCKING_REFUNDS)) {
                    notifications.notifyOnce(order.getParticipant(), "logistics-arrived:" + order.getId(),
                        "국내 입고 완료", "수령 정보와 배송 방법을 확인해 주세요.",
                        "/mypage/orders/" + order.getId());
                }
            }
        }
        return logisticsView(current);
    }

    @Transactional
    public PaymentView submitRecipient(UUID orderId, RecipientRequest request, Authentication authentication) {
        User participant = users.requireConfigured(authentication);
        GroupBuyOrder reference = orders.findById(orderId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        groups.lockActiveById(reference.getGroupBuy().getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구를 찾을 수 없습니다."));
        GroupBuyOrder order = orders.lockById(orderId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        if (!order.getParticipant().getId().equals(participant.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다.");
        }
        if (order.getStatus() != OrderStatus.CONFIRMED) {
            throw conflict("1차금 입금 확인된 주문만 배송 정보를 제출할 수 있습니다.");
        }
        if (refunds.existsByOrder_IdAndStatusIn(orderId, BLOCKING_REFUNDS)) {
            throw conflict("환불 요청·검토 중이거나 환불 완료된 주문은 수령 정보를 변경할 수 없습니다.");
        }
        SecondPaymentBatch currentBatch = batches.findFirstByGroupBuy_IdAndCurrentBatchTrue(order.getGroupBuy().getId()).orElse(null);
        if (currentBatch != null && payments.findByBatch_IdAndOrder_Id(currentBatch.getId(), orderId).isPresent()) {
            throw conflict("2차금 안내가 확정된 뒤에는 배송 정보를 직접 변경할 수 없습니다. 공구장에게 정정을 요청해 주세요.");
        }
        GroupBuyLogistics groupLogistics = logistics.findByGroupBuyId(order.getGroupBuy().getId()).orElse(null);
        if (groupLogistics == null || groupLogistics.getStatus() != LogisticsStatus.ARRIVED) {
            throw conflict("국내 입고 완료 후 배송 정보를 제출할 수 있습니다.");
        }
        Shipment shipment = shipments.findByOrder_Id(orderId)
            .orElseGet(() -> shipments.save(new Shipment(order,
                com.moagonggu.backend.domain.enums.ShipmentStatus.PREPARING)));
        if (groupLogistics.getRecipientDeadline() != null
            && !Instant.now().isBefore(groupLogistics.getRecipientDeadline())
            && !shipment.isLateSubmissionAllowed()) {
            shipment.markOverdue();
            throw conflict("배송지 제출 기한이 지났습니다. 공구장에게 개별 제출 허용을 요청해 주세요.");
        }
        if (shipment.getShippedAt() != null || shipment.getDeliveredAt() != null
            || shipment.getStatus() == com.moagonggu.backend.domain.enums.ShipmentStatus.SHIPPED
            || shipment.getStatus() == com.moagonggu.backend.domain.enums.ShipmentStatus.IN_TRANSIT
            || shipment.getStatus() == com.moagonggu.backend.domain.enums.ShipmentStatus.DELIVERED
            || shipment.getStatus() == com.moagonggu.backend.domain.enums.ShipmentStatus.RETURNED) {
            throw conflict("이미 발송된 주문은 수령 정보를 변경할 수 없습니다.");
        }
        validateRecipient(request);
        boolean changed = shipment.hasValidRecipient() && (
            shipment.getDeliveryMethod() != request.deliveryMethod()
            || !java.util.Objects.equals(shipment.getRecipientName(), clean(request.recipientName()))
            || !java.util.Objects.equals(shipment.getRecipientPhone(), clean(request.recipientPhone()))
            || !java.util.Objects.equals(shipment.getPostalCode(), clean(request.postalCode()))
            || !java.util.Objects.equals(shipment.getAddressLine1(), clean(request.addressLine1()))
            || !java.util.Objects.equals(shipment.getAddressLine2(), clean(request.addressLine2()))
            || !java.util.Objects.equals(shipment.getStoreName(), clean(request.storeName()))
            || !java.util.Objects.equals(shipment.getStoreAddress(), clean(request.storeAddress())));
        shipment.updateRecipient(request.deliveryMethod(), clean(request.recipientName()), clean(request.recipientPhone()),
            clean(request.postalCode()), clean(request.addressLine1()), clean(request.addressLine2()),
            clean(request.storeName()), clean(request.storeAddress()), clean(request.storeId()));
        shipment.markRecipientSubmitted(Instant.now(), changed);
        List<GroupBuyOrder> groupOrders = orders.findByGroupBuy_IdOrderByCreatedAtDesc(order.getGroupBuy().getId());
        long target = groupOrders.stream().filter(candidate -> candidate.getStatus() == OrderStatus.CONFIRMED).count();
        long submitted = groupOrders.stream().filter(candidate -> candidate.getStatus() == OrderStatus.CONFIRMED)
            .filter(candidate -> shipments.findByOrder_Id(candidate.getId()).map(Shipment::hasValidRecipient).orElse(false)).count();
        notifications.notifyOnce(order.getGroupBuy().getLeader(),
            "recipient-submitted:" + orderId + ":" + shipment.getRecipientRevision(),
            changed ? "배송지 정보 변경" : "배송지 제출 완료",
            "배송지 제출 현황 " + submitted + "/" + target + "명" + (changed ? " · 변경 정보 재확인 필요" : ""),
            "/mypage/hosted/" + order.getGroupBuy().getId() + "/recipients");
        return unpublishedView(order, Set.of());
    }

    @Transactional
    public HostView publish(UUID groupBuyId, PublishRequest request, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        GroupBuy group = groups.lockActiveById(groupBuyId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구를 찾을 수 없습니다."));
        requireLeader(group, leader);
        validatePublishRequest(request, group);
        GroupBuyLogistics groupLogistics = logistics.findByGroupBuyId(groupBuyId).orElse(null);
        if (groupLogistics == null || groupLogistics.getStatus() != LogisticsStatus.ARRIVED) {
            throw conflict("국내 입고 완료 후 2차금을 안내할 수 있습니다.");
        }
        SecondPaymentBatch previous = batches.findFirstByGroupBuy_IdAndCurrentBatchTrue(groupBuyId).orElse(null);
        Set<UUID> batchOrderIds = previous == null ? Set.of()
            : payments.findByBatch_IdOrderByOrder_IdAsc(previous.getId()).stream()
                .map(payment -> payment.getOrder().getId()).collect(java.util.stream.Collectors.toSet());
        List<GroupBuyOrder> eligible = eligibleOrders(
            orders.lockByGroupBuyIdAndStatus(groupBuyId, OrderStatus.CONFIRMED), batchOrderIds);
        if (eligible.isEmpty()) throw conflict("2차금 정산 대상 참여자가 없습니다.");
        for (GroupBuyOrder order : eligible) {
            Shipment shipment = shipments.findByOrder_Id(order.getId()).orElse(null);
            if (shipment == null || !shipment.hasValidRecipient()) {
                throw conflict("모든 정산 대상 참여자가 배송 방법과 수령 정보를 제출해야 합니다.");
            }
        }
        Map<UUID, Long> shares = allocate(request, eligible);
        Map<UUID, OrderCost> costs = costs(request, eligible);
        if (previous != null) {
            if (request.correctionReason() == null || request.correctionReason().isBlank()) {
                throw conflict("기존 안내를 정정하려면 정정 사유가 필요합니다.");
            }
            previous.archive();
            batches.saveAndFlush(previous);
        } else if (request.correctionReason() != null && !request.correctionReason().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "최초 안내에는 정정 사유를 입력하지 않습니다.");
        }
        SecondPaymentBatch batch = batches.save(new SecondPaymentBatch(group, request.internationalTotal(),
            participantCount(eligible), request.allocationMethod(), group.getBankName(), group.getBankAccount(),
            group.getBankHolder(), Instant.now().plusSeconds(request.paymentHours() * 3600L), leader.getId(),
            previous == null ? null : previous.getId(), previous == null ? null : request.correctionReason().strip()));
        for (GroupBuyOrder order : eligible) {
            OrderCost cost = costs.get(order.getId());
            SecondPayment oldPayment = previous == null ? null
                : payments.findByBatch_IdAndOrder_Id(previous.getId(), order.getId()).orElse(null);
            long additionalFee = adjustmentTotal(cost.adjustments());
            SecondPayment payment = new SecondPayment(batch, order, shares.get(order.getId()),
                cost.domesticFee(), additionalFee);
            if (oldPayment != null) {
                boolean sameAmount = oldPayment.getInternationalShare() == payment.getInternationalShare()
                    && oldPayment.getDomesticFee() == payment.getDomesticFee()
                    && oldPayment.getAdditionalFee() == payment.getAdditionalFee();
                if (oldPayment.getStatus() == SecondPaymentStatus.CONFIRMED
                    || oldPayment.getStatus() == SecondPaymentStatus.NO_PAYMENT) {
                    if (!sameAmount || !sameAdjustments(oldPayment, cost.adjustments())) {
                        throw conflict("이미 입금 확인된 주문의 금액은 정정할 수 없습니다. 기존 금액을 유지하거나 별도 협의해 주세요.");
                    }
                }
                payment.preservePriorState(oldPayment, sameAmount);
            }
            payments.save(payment);
            for (AdjustmentRequest adjustment : cost.adjustments()) {
                adjustments.save(new SecondPaymentAdjustment(payment, adjustment.label().strip(), adjustment.amount(),
                    clean(adjustment.description())));
            }
            if (oldPayment == null || payment.getStatus() == SecondPaymentStatus.PENDING) {
                notifications.notifyOnce(order.getParticipant(),
                    "second-payment:" + batch.getId() + ":" + order.getId(),
                    previous == null ? "2차금 안내" : "2차금 안내 정정",
                    payment.getTotalAmount() == 0 ? "추가 입금이 필요하지 않습니다."
                        : "확정된 2차금 안내와 입금 기한을 확인해 주세요.",
                    "/mypage/orders/" + order.getId());
            }
        }
        return host(groupBuyId, authentication);
    }

    @Transactional
    public PaymentView confirmPayment(UUID orderId, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        GroupBuyOrder reference = orders.findById(orderId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        groups.lockActiveById(reference.getGroupBuy().getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구를 찾을 수 없습니다."));
        GroupBuyOrder order = orders.lockById(orderId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        requireLeader(order.getGroupBuy(), leader);
        if (order.getStatus() != OrderStatus.CONFIRMED
            || refunds.existsByOrder_IdAndStatusIn(orderId, BLOCKING_REFUNDS)) {
            throw conflict("취소·환불 중인 주문은 2차금 입금을 확인할 수 없습니다.");
        }
        SecondPaymentBatch batch = batches.findFirstByGroupBuy_IdAndCurrentBatchTrue(order.getGroupBuy().getId())
            .orElseThrow(() -> conflict("확정된 2차금 안내가 없습니다."));
        SecondPayment payment = payments.lockByBatchAndOrder(batch.getId(), orderId)
            .orElseThrow(() -> conflict("이 주문의 2차금 안내를 찾을 수 없습니다."));
        if (payment.getStatus() != SecondPaymentStatus.PENDING) {
            throw conflict("입금 대기 상태의 2차금만 확인할 수 있습니다.");
        }
        payment.confirm(leader.getId(), Instant.now());
        notifications.notifyOnce(order.getParticipant(),
            "second-payment-confirmed:" + payment.getId(), "2차금 입금 확인",
            "공구장이 실제 입금 내역을 확인했습니다.",
            "/mypage/orders/" + order.getId());
        return paymentView(payment, true);
    }

    @Transactional
    public PaymentView reportPayment(UUID orderId, Authentication authentication) {
        User participant = users.requireConfigured(authentication);
        GroupBuyOrder order = orders.findById(orderId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        groups.lockActiveById(order.getGroupBuy().getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구를 찾을 수 없습니다."));
        order = orders.lockById(orderId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        if (!order.getParticipant().getId().equals(participant.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다.");
        }
        if (order.getStatus() != OrderStatus.CONFIRMED
            || refunds.existsByOrder_IdAndStatusIn(orderId, BLOCKING_REFUNDS)) {
            throw conflict("취소·환불 중인 주문은 입금 신고할 수 없습니다.");
        }
        SecondPaymentBatch batch = batches.findFirstByGroupBuy_IdAndCurrentBatchTrue(order.getGroupBuy().getId())
            .orElseThrow(() -> conflict("확정된 2차금 안내가 없습니다."));
        SecondPayment payment = payments.lockByBatchAndOrder(batch.getId(), orderId)
            .orElseThrow(() -> conflict("이 주문의 2차금 안내를 찾을 수 없습니다."));
        if (payment.getStatus() != SecondPaymentStatus.PENDING) {
            throw conflict("입금 대기 상태의 2차금만 신고할 수 있습니다.");
        }
        if (payment.getPaymentReportedAt() == null) {
            payment.reportPayment(participant.getId(), Instant.now());
            notifications.notifyOnce(order.getGroupBuy().getLeader(),
                "second-payment-reported:" + payment.getId(), "2차금 입금 신고",
                order.getParticipant().getDisplayName() + "님이 입금을 신고했습니다. 은행 내역을 확인해 주세요.",
                "/mypage/hosted/" + order.getGroupBuy().getId() + "/orders");
        }
        return paymentView(payment, true);
    }

    public boolean deliveryEligible(UUID orderId) {
        SecondPayment payment = payments.findFirstByOrder_IdAndBatch_CurrentBatchTrue(orderId).orElse(null);
        return payment != null && (payment.getStatus() == SecondPaymentStatus.CONFIRMED
            || payment.getStatus() == SecondPaymentStatus.NO_PAYMENT);
    }

    private List<GroupBuyOrder> eligibleOrders(List<GroupBuyOrder> candidates, Set<UUID> batchOrderIds) {
        return candidates.stream()
            .filter(order -> order.getStatus() == OrderStatus.CONFIRMED)
            .filter(order -> !refunds.existsByOrder_IdAndStatusIn(order.getId(), BLOCKING_REFUNDS))
            .filter(order -> batchOrderIds.contains(order.getId()) || shipments.findByOrder_Id(order.getId())
                .map(shipment -> shipment.getRecipientStatus() != com.moagonggu.backend.domain.enums.RecipientStatus.SETTLEMENT_EXCLUDED)
                .orElse(true))
            .filter(order -> batchOrderIds.contains(order.getId()) || !shipmentActuallyStarted(order.getId()))
            .sorted(Comparator.comparing(GroupBuyOrder::getId))
            .toList();
    }

    private boolean shipmentActuallyStarted(UUID orderId) {
        return shipments.findByOrder_Id(orderId).map(shipment ->
            shipment.getShippedAt() != null || shipment.getDeliveredAt() != null
                || shipment.getStatus() == com.moagonggu.backend.domain.enums.ShipmentStatus.SHIPPED
                || shipment.getStatus() == com.moagonggu.backend.domain.enums.ShipmentStatus.IN_TRANSIT
                || shipment.getStatus() == com.moagonggu.backend.domain.enums.ShipmentStatus.DELIVERED
                || shipment.getStatus() == com.moagonggu.backend.domain.enums.ShipmentStatus.RETURNED
        ).orElse(false);
    }

    private boolean sameAdjustments(SecondPayment payment, List<AdjustmentRequest> requested) {
        List<SecondPaymentAdjustment> existing = adjustments.findBySecondPayment_IdOrderByCreatedAtAsc(payment.getId());
        if (existing.size() != requested.size()) return false;
        for (int index = 0; index < existing.size(); index++) {
            SecondPaymentAdjustment old = existing.get(index);
            AdjustmentRequest next = requested.get(index);
            if (!old.getLabel().equals(next.label().strip()) || old.getAmount() != next.amount()
                || !java.util.Objects.equals(old.getDescription(), clean(next.description()))) return false;
        }
        return true;
    }

    private Map<UUID, Long> allocate(PublishRequest request, List<GroupBuyOrder> eligible) {
        Map<UUID, Long> result = new HashMap<>();
        if (request.allocationMethod() == AllocationMethod.MANUAL) {
            if (request.manualAllocations() == null) throw invalid("수동 분담 금액을 입력해 주세요.");
            Set<UUID> seen = new HashSet<>();
            long total = 0;
            for (Allocation allocation : request.manualAllocations()) {
                if (allocation == null || allocation.orderId() == null || allocation.amount() < 0
                    || allocation.amount() > MAX_WON
                    || !seen.add(allocation.orderId())) throw invalid("수동 분담 금액을 확인해 주세요.");
                result.put(allocation.orderId(), allocation.amount());
                if (allocation.amount() > request.internationalTotal() - total) {
                    throw conflict("수동 분담 금액의 합계가 국제배송비 총액을 초과했습니다.");
                }
                total += allocation.amount();
            }
            if (seen.size() != eligible.size() || !eligible.stream().allMatch(order -> seen.contains(order.getId()))
                || total != request.internationalTotal()) {
                throw conflict("수동 분담 금액은 정산 대상과 일치하고 합계가 국제배송비 총액과 같아야 합니다.");
            }
            return result;
        }
        long totalWeight = 0;
        Map<UUID, Long> weights = new HashMap<>();
        for (GroupBuyOrder order : eligible) {
            long weight = request.allocationMethod() == AllocationMethod.EQUAL ? 1
                : orderItems.findByOrder_IdOrderByProduct_IdAsc(order.getId()).stream().mapToLong(OrderItem::getQuantity).sum();
            if (weight < 1) throw conflict("정산 대상 주문의 상품 수량을 확인할 수 없습니다.");
            weights.put(order.getId(), weight);
            totalWeight = Math.addExact(totalWeight, weight);
        }
        long assigned = 0;
        for (GroupBuyOrder order : eligible) {
            long share = BigInteger.valueOf(request.internationalTotal()).multiply(BigInteger.valueOf(weights.get(order.getId())))
                .divide(BigInteger.valueOf(totalWeight)).longValueExact();
            result.put(order.getId(), share);
            assigned = Math.addExact(assigned, share);
        }
        long remainder = request.internationalTotal() - assigned;
        for (int i = 0; remainder > 0; i++, remainder--) {
            GroupBuyOrder order = eligible.get(i % eligible.size());
            result.compute(order.getId(), (id, value) -> value + 1);
        }
        return result;
    }

    private Map<UUID, OrderCost> costs(PublishRequest request, List<GroupBuyOrder> eligible) {
        if (request.orderCosts() == null || request.orderCosts().size() != eligible.size()) {
            throw invalid("각 정산 대상 주문의 국내배송비와 추가 비용을 입력해 주세요.");
        }
        Set<UUID> expected = new HashSet<>();
        eligible.forEach(order -> expected.add(order.getId()));
        Map<UUID, OrderCost> result = new HashMap<>();
        for (OrderCost cost : request.orderCosts()) {
            if (cost == null || cost.orderId() == null || cost.domesticFee() < 0 || cost.domesticFee() > MAX_WON
                || !expected.contains(cost.orderId()) || result.containsKey(cost.orderId())) {
                throw invalid("주문별 국내배송비를 확인해 주세요.");
            }
            List<AdjustmentRequest> orderAdjustments = cost.adjustments() == null ? List.of() : cost.adjustments();
            if (orderAdjustments.size() > 50) throw invalid("주문별 추가 비용은 50개까지 입력할 수 있습니다.");
            for (AdjustmentRequest adjustment : orderAdjustments) {
                if (adjustment == null || adjustment.label() == null || adjustment.label().isBlank()
                    || adjustment.label().strip().length() > 100 || adjustment.amount() < 0
                    || adjustment.amount() > MAX_WON || (adjustment.description() != null && adjustment.description().length() > 500)) {
                    throw invalid("기타 비용 항목을 확인해 주세요.");
                }
            }
            if (adjustmentTotal(orderAdjustments) > MAX_WON) throw invalid("기타 비용 합계가 허용 한도를 초과했습니다.");
            result.put(cost.orderId(), new OrderCost(cost.orderId(), cost.domesticFee(), orderAdjustments));
        }
        return result;
    }

    private void validatePublishRequest(PublishRequest request, GroupBuy group) {
        if (request == null || request.internationalTotal() < 0 || request.internationalTotal() > MAX_WON
            || request.allocationMethod() == null || request.paymentHours() < 1 || request.paymentHours() > 168) {
            throw invalid("국제배송비, 분담 방식과 입금 기한을 확인해 주세요.");
        }
        if (group.getBankName() == null || group.getBankAccount() == null || group.getBankHolder() == null) {
            throw conflict("먼저 공구 입금 계좌를 설정해 주세요.");
        }
    }

    private void validateRecipient(RecipientRequest request) {
        if (request == null || request.deliveryMethod() == null
            || !validText(request.recipientName(), 80) || !validPhone(request.recipientPhone())) {
            throw invalid("배송 방법, 수령인과 연락처를 확인해 주세요.");
        }
        if (request.deliveryMethod() == DeliveryMethod.HOME) {
            if (request.postalCode() == null || !request.postalCode().matches("[0-9]{5}")
                || !validText(request.addressLine1(), 255) || !validOptional(request.addressLine2(), 255)
                || request.storeName() != null || request.storeAddress() != null || request.storeId() != null) {
                throw invalid("일반 택배의 우편번호와 주소를 확인해 주세요.");
            }
        } else if (!validText(request.storeName(), 120) || !validText(request.storeAddress(), 255)
            || !validOptional(request.storeId(), 100)
            || request.postalCode() != null || request.addressLine1() != null || request.addressLine2() != null
            || request.deliveryMethod() == DeliveryMethod.CU_HALF && !request.storeName().toUpperCase().contains("CU")
            || request.deliveryMethod() == DeliveryMethod.GS_HALF && !request.storeName().toUpperCase().contains("GS25")) {
            throw invalid("선택한 편의점 브랜드의 점포명과 위치를 확인해 주세요.");
        }
    }

    private PaymentView unpublishedView(GroupBuyOrder order, Set<UUID> batchOrderIds) {
        Shipment shipment = shipments.findByOrder_Id(order.getId()).orElse(null);
        boolean ready = shipment != null && shipment.hasValidRecipient();
        boolean blockingRefund = refunds.existsByOrder_IdAndStatusIn(order.getId(), BLOCKING_REFUNDS);
        boolean billingEligible = order.getStatus() == OrderStatus.CONFIRMED && !blockingRefund
            && (batchOrderIds.contains(order.getId()) || !shipmentActuallyStarted(order.getId()));
        String exclusionReason = exclusionReason(order, blockingRefund,
            shipmentActuallyStarted(order.getId()), batchOrderIds.contains(order.getId()), ready);
        return new PaymentView(order.getId(), null, order.getStatus(), order.getParticipant().getDisplayName(),
            quantity(order),
            deliveryMethod(shipment), shipment == null ? null : shipment.getRecipientName(),
            shipment == null ? null : shipment.getRecipientPhone(), shipment == null ? null : shipment.getPostalCode(),
            shipment == null ? null : shipment.getAddressLine1(), shipment == null ? null : shipment.getAddressLine2(),
            shipment == null ? null : shipment.getStoreName(), shipment == null ? null : shipment.getStoreAddress(),
            shipment == null ? null : shipment.getStoreId(), 0, 0, null, 0, 0, 0, 0, null,
            null, null, null, null, null, null, null, null, List.of(), false,
            billingEligible, ready, exclusionReason);
    }

    private PaymentView paymentView(SecondPayment payment, boolean includeRecipient) {
        SecondPaymentBatch batch = payment.getBatch();
        GroupBuyOrder order = payment.getOrder();
        Shipment shipment = shipments.findByOrder_Id(order.getId()).orElse(null);
        List<AdjustmentView> detail = adjustments.findBySecondPayment_IdOrderByCreatedAtAsc(payment.getId()).stream()
            .map(row -> new AdjustmentView(row.getLabel(), row.getAmount(), row.getDescription())).toList();
        boolean overdue = payment.getStatus() == SecondPaymentStatus.PENDING && Instant.now().isAfter(batch.getPaymentDeadline());
        boolean blockingRefund = refunds.existsByOrder_IdAndStatusIn(order.getId(), BLOCKING_REFUNDS);
        boolean billingEligible = order.getStatus() == OrderStatus.CONFIRMED && !blockingRefund;
        String exclusionReason = exclusionReason(order, blockingRefund, shipmentActuallyStarted(order.getId()), true,
            shipment != null && shipment.hasValidRecipient());
        return new PaymentView(order.getId(), batch.getId(), order.getStatus(), order.getParticipant().getDisplayName(),
            quantity(order),
            includeRecipient ? deliveryMethod(shipment) : null,
            includeRecipient && shipment != null ? shipment.getRecipientName() : null,
            includeRecipient && shipment != null ? shipment.getRecipientPhone() : null,
            includeRecipient && shipment != null ? shipment.getPostalCode() : null,
            includeRecipient && shipment != null ? shipment.getAddressLine1() : null,
            includeRecipient && shipment != null ? shipment.getAddressLine2() : null,
            includeRecipient && shipment != null ? shipment.getStoreName() : null,
            includeRecipient && shipment != null ? shipment.getStoreAddress() : null,
            includeRecipient && shipment != null ? shipment.getStoreId() : null,
            batch.getInternationalTotal(), batch.getParticipantCount(), batch.getAllocationMethod(),
            payment.getInternationalShare(), payment.getDomesticFee(), payment.getAdditionalFee(), payment.getTotalAmount(),
            payment.getStatus(), batch.getPaymentDeadline(), batch.getBankName(), batch.getBankAccount(),
            batch.getBankHolder(), payment.getConfirmedAt(), payment.getPaymentReportedAt(),
            shipment == null ? null : shipment.getShippedAt(), shipment == null ? null : shipment.getDeliveredAt(),
            detail, overdue, billingEligible,
            shipment != null && shipment.hasValidRecipient(),
            exclusionReason);
    }

    private String exclusionReason(GroupBuyOrder order, boolean blockingRefund, boolean shipped,
            boolean alreadySettled, boolean recipientReady) {
        if (order.getStatus() != OrderStatus.CONFIRMED) return "주문이 입금 확인 상태가 아닙니다.";
        if (blockingRefund) return "환불 요청·검토 또는 환불 완료 상태입니다.";
        if (shipped && !alreadySettled) return "이미 발송된 주문은 신규 2차금 정산에서 제외됩니다.";
        if (!recipientReady) return "참여자의 수령 정보가 아직 제출되지 않았습니다.";
        return null;
    }

    private LogisticsView logisticsView(GroupBuyLogistics value) {
        return value == null ? new LogisticsView(LogisticsStatus.NOT_STARTED, null, null, null)
            : new LogisticsView(value.getStatus(), value.getArrivedAt(), value.getArrivedBy(), value.getRecipientDeadline());
    }

    private DeliveryMethod deliveryMethod(Shipment shipment) {
        if (shipment == null) return null;
        return shipment.getDeliveryMethod() == null && shipment.hasValidRecipient() ? DeliveryMethod.HOME : shipment.getDeliveryMethod();
    }

    private int participantCount(List<GroupBuyOrder> eligible) {
        return (int) eligible.stream().map(order -> order.getParticipant().getId()).distinct().count();
    }

    private long adjustmentTotal(List<AdjustmentRequest> values) {
        if (values == null) return 0;
        long total = 0;
        for (AdjustmentRequest value : values) {
            if (value.amount() > MAX_WON - total) throw invalid("기타 비용 합계가 허용 한도를 초과했습니다.");
            total += value.amount();
        }
        return total;
    }

    private long quantity(GroupBuyOrder order) {
        return orderItems.findByOrder_IdOrderByProduct_IdAsc(order.getId()).stream()
            .mapToLong(OrderItem::getQuantity).sum();
    }

    private RecipientView recipientView(Shipment shipment) {
        return shipment == null || !shipment.hasValidRecipient() ? null : new RecipientView(deliveryMethod(shipment), shipment.getRecipientName(),
            shipment.getRecipientPhone(), shipment.getPostalCode(), shipment.getAddressLine1(),
            shipment.getAddressLine2(), shipment.getStoreName(), shipment.getStoreAddress(), shipment.getStoreId());
    }

    private GroupBuy requireLeaderGroup(UUID groupBuyId, User leader) {
        GroupBuy group = groups.findByIdAndDeletedAtIsNull(groupBuyId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구를 찾을 수 없습니다."));
        requireLeader(group, leader);
        return group;
    }

    private void requireLeader(GroupBuy group, User user) {
        if (!group.getLeader().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "해당 공구의 공구장만 정산을 관리할 수 있습니다.");
        }
    }

    private boolean validText(String value, int max) {
        return value != null && !value.isBlank() && value.strip().length() <= max
            && value.codePoints().noneMatch(Character::isISOControl);
    }
    private boolean validOptional(String value, int max) {
        return value == null || value.strip().length() <= max && value.codePoints().noneMatch(Character::isISOControl);
    }
    private boolean validPhone(String value) {
        return value != null && value.matches("[0-9+() -]{9,32}")
            && value.replaceAll("[^0-9]", "").matches("[0-9]{9,15}");
    }
    private String clean(String value) { return value == null || value.isBlank() ? null : value.strip(); }
    private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
    private ResponseStatusException invalid(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
