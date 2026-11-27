package com.moagonggu.backend.order;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyLogistics;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.OrderItem;
import com.moagonggu.backend.domain.SecondPayment;
import com.moagonggu.backend.domain.SecondPaymentBatch;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.AllocationMethod;
import com.moagonggu.backend.domain.enums.DeliveryMethod;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.domain.enums.LogisticsStatus;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.SecondPaymentStatus;
import com.moagonggu.backend.domain.enums.ShipmentStatus;
import com.moagonggu.backend.domain.enums.UserStatus;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class SecondPaymentServiceTests {
    private final GroupBuyRepository groups = mock(GroupBuyRepository.class);
    private final GroupBuyOrderRepository orders = mock(GroupBuyOrderRepository.class);
    private final OrderItemRepository items = mock(OrderItemRepository.class);
    private final ShipmentRepository shipments = mock(ShipmentRepository.class);
    private final RefundRequestRepository refunds = mock(RefundRequestRepository.class);
    private final GroupBuyLogisticsRepository logistics = mock(GroupBuyLogisticsRepository.class);
    private final SecondPaymentBatchRepository batches = mock(SecondPaymentBatchRepository.class);
    private final SecondPaymentRepository payments = mock(SecondPaymentRepository.class);
    private final SecondPaymentAdjustmentRepository adjustments = mock(SecondPaymentAdjustmentRepository.class);
    private final CurrentUserResolver users = mock(CurrentUserResolver.class);
    private final MemberNotificationService notifications = mock(MemberNotificationService.class);
    private final Authentication authentication = mock(Authentication.class);
    private final UUID groupId = UUID.fromString("00000000-0000-4000-8000-000000000100");
    private final User leader = new User("leader@example.test", "Leader", null, UserStatus.ACTIVE);
    private final UUID leaderId = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private final GroupBuy group = new GroupBuy("Group", null, leader, GroupBuyStatus.CLOSED,
        Instant.now().minusSeconds(3600), Instant.now().minusSeconds(60), GroupBuyType.ORDER);
    private final GroupBuyLogistics arrived = new GroupBuyLogistics(group);
    private final Map<UUID, GroupBuyOrder> ordersById = new HashMap<>();
    private final Map<UUID, Shipment> shipmentsByOrder = new HashMap<>();
    private final Map<UUID, List<OrderItem>> itemsByOrder = new HashMap<>();
    private final List<SecondPayment> savedPayments = new ArrayList<>();
    private SecondPaymentBatch currentBatch;
    private SecondPaymentService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(leader, "id", leaderId);
        ReflectionTestUtils.setField(group, "id", groupId);
        group.configureBank("TEST BANK", "0000000000", "TEST LEADER", 24);
        arrived.advance(LogisticsStatus.EXTERNAL_ORDERED, leaderId, Instant.now());
        arrived.advance(LogisticsStatus.INTERNATIONAL_SHIPPING, leaderId, Instant.now());
        arrived.advance(LogisticsStatus.ARRIVED, leaderId, Instant.now());
        when(users.requireConfigured(authentication)).thenReturn(leader);
        when(groups.lockActiveById(groupId)).thenReturn(Optional.of(group));
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        when(logistics.findByGroupBuyId(groupId)).thenReturn(Optional.of(arrived));
        when(logistics.lockByGroupBuyId(groupId)).thenReturn(Optional.of(arrived));
        when(refunds.existsByOrder_IdAndStatusIn(any(), anyCollection())).thenReturn(false);
        when(orders.findByGroupBuy_IdOrderByCreatedAtDesc(groupId)).thenAnswer(call -> new ArrayList<>(ordersById.values()));
        when(orders.lockByGroupBuyIdAndStatus(eq(groupId), eq(OrderStatus.CONFIRMED)))
            .thenAnswer(call -> ordersById.values().stream().filter(order -> order.getStatus() == OrderStatus.CONFIRMED).toList());
        when(orders.findById(any())).thenAnswer(call -> Optional.ofNullable(ordersById.get(call.getArgument(0))));
        when(orders.findByIdAndParticipant_Id(any(), any())).thenAnswer(call -> {
            GroupBuyOrder order = ordersById.get(call.getArgument(0));
            return order != null && order.getParticipant().getId().equals(call.getArgument(1))
                ? Optional.of(order) : Optional.empty();
        });
        when(orders.lockById(any())).thenAnswer(call -> Optional.ofNullable(ordersById.get(call.getArgument(0))));
        when(shipments.findByOrder_Id(any())).thenAnswer(call -> Optional.ofNullable(shipmentsByOrder.get(call.getArgument(0))));
        when(items.findByOrder_IdOrderByProduct_IdAsc(any()))
            .thenAnswer(call -> itemsByOrder.getOrDefault(call.getArgument(0), List.of()));
        when(batches.findFirstByGroupBuy_IdAndCurrentBatchTrue(groupId)).thenAnswer(call ->
            Optional.ofNullable(currentBatch != null && currentBatch.isCurrentBatch() ? currentBatch : null));
        when(batches.save(any())).thenAnswer(call -> {
            currentBatch = call.getArgument(0);
            ReflectionTestUtils.setField(currentBatch, "id", UUID.randomUUID());
            return currentBatch;
        });
        when(batches.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        when(payments.save(any())).thenAnswer(call -> {
            SecondPayment payment = call.getArgument(0);
            savedPayments.add(payment);
            return payment;
        });
        when(payments.findByBatch_IdOrderByOrder_IdAsc(any())).thenAnswer(call -> savedPayments.stream()
            .filter(payment -> payment.getBatch().getId().equals(call.getArgument(0)))
            .sorted(java.util.Comparator.comparing(payment -> payment.getOrder().getId())).toList());
        when(payments.findByBatch_IdAndOrder_Id(any(), any())).thenAnswer(call -> savedPayments.stream()
            .filter(payment -> payment.getBatch().getId().equals(call.getArgument(0)))
            .filter(payment -> payment.getOrder().getId().equals(call.getArgument(1))).findFirst());
        when(payments.findFirstByOrder_IdAndBatch_CurrentBatchTrue(any())).thenAnswer(call -> savedPayments.stream()
            .filter(payment -> payment.getOrder().getId().equals(call.getArgument(0)))
            .filter(payment -> payment.getBatch().isCurrentBatch()).findFirst());
        when(payments.lockByBatchAndOrder(any(), any())).thenAnswer(call -> savedPayments.stream()
            .filter(payment -> payment.getBatch().getId().equals(call.getArgument(0)))
            .filter(payment -> payment.getOrder().getId().equals(call.getArgument(1))).findFirst());
        when(adjustments.findBySecondPayment_IdOrderByCreatedAtAsc(any())).thenReturn(List.of());
        service = new SecondPaymentService(groups, orders, items, shipments, refunds, logistics,
            batches, payments, adjustments, users, notifications);
    }

    @Test
    void participantPaymentReportIsIdempotentAndDoesNotConfirmPayment() {
        GroupBuyOrder order = addOrders(1, 1).get(0);
        service.publish(groupId, request(1_000, AllocationMethod.EQUAL, List.of(order)), authentication);
        when(users.requireConfigured(authentication)).thenReturn(order.getParticipant());

        var first = service.reportPayment(order.getId(), authentication);
        var repeated = service.reportPayment(order.getId(), authentication);

        assertEquals(SecondPaymentStatus.PENDING, first.status());
        assertNotNull(first.paymentReportedAt());
        assertEquals(first.paymentReportedAt(), repeated.paymentReportedAt());
        verify(notifications, org.mockito.Mockito.times(1)).notifyOnce(any(),
            org.mockito.ArgumentMatchers.contains("second-payment-reported:"),
            eq("2차금 입금 신고"), anyString(), anyString());
    }

    @Test
    void correctingBatchPreservesPreviouslyConfirmedPaymentAndAmount() {
        GroupBuyOrder order = addOrders(1, 1).get(0);
        service.publish(groupId, request(1_000, AllocationMethod.EQUAL, List.of(order)), authentication);
        service.confirmPayment(order.getId(), authentication);

        var corrected = service.publish(groupId, new SecondPaymentService.PublishRequest(1_000,
            AllocationMethod.EQUAL, null, costs(List.of(order)), 72, "Correction"), authentication);

        assertEquals(SecondPaymentStatus.CONFIRMED, corrected.payments().get(0).status());
        assertEquals(1_000, corrected.payments().get(0).totalAmount());
        assertNotNull(corrected.payments().get(0).confirmedAt());
        verify(notifications).notifyOnce(eq(order.getParticipant()),
            org.mockito.ArgumentMatchers.startsWith("second-payment-confirmed:"),
            eq("2차금 입금 확인"), anyString(), anyString());
    }

    @Test
    void missedParticipantCanBeAddedWithoutChargingAConfirmedOrderAgain() {
        List<GroupBuyOrder> participants = addOrders(2, 1);
        GroupBuyOrder paidOrder = participants.get(0);
        GroupBuyOrder omittedOrder = participants.get(1);
        ReflectionTestUtils.setField(omittedOrder, "status", OrderStatus.PENDING);
        service.publish(groupId, request(1_000, AllocationMethod.EQUAL, List.of(paidOrder)), authentication);
        service.confirmPayment(paidOrder.getId(), authentication);

        ReflectionTestUtils.setField(omittedOrder, "status", OrderStatus.CONFIRMED);
        var hostBeforeCorrection = service.host(groupId, authentication);
        assertEquals(2, hostBeforeCorrection.eligibleParticipants());
        assertTrue(hostBeforeCorrection.payments().stream().anyMatch(row ->
            row.orderId().equals(omittedOrder.getId()) && row.batchId() == null));

        var correction = new SecondPaymentService.PublishRequest(1_000, AllocationMethod.MANUAL,
            List.of(new SecondPaymentService.Allocation(paidOrder.getId(), 1_000),
                new SecondPaymentService.Allocation(omittedOrder.getId(), 0)),
            costs(participants), 72, "Add the omitted order without changing the confirmed charge");
        var corrected = service.publish(groupId, correction, authentication);

        assertEquals(SecondPaymentStatus.CONFIRMED, corrected.payments().get(0).status());
        assertEquals(1_000, corrected.payments().get(0).totalAmount());
        assertEquals(SecondPaymentStatus.NO_PAYMENT, corrected.payments().get(1).status());
    }

    @Test
    void arrivalAndPaymentPublicationCreateParticipantNotifications() {
        GroupBuyOrder order = addOrders(1, 1).get(0);
        GroupBuyLogistics inProgress = new GroupBuyLogistics(group);
        when(logistics.lockByGroupBuyId(groupId)).thenReturn(Optional.of(inProgress));
        service.advanceLogistics(groupId, LogisticsStatus.EXTERNAL_ORDERED, authentication);
        service.advanceLogistics(groupId, LogisticsStatus.INTERNATIONAL_SHIPPING, authentication);
        service.advanceLogistics(groupId, LogisticsStatus.ARRIVED, authentication);

        var result = service.publish(groupId, request(500, AllocationMethod.EQUAL, List.of(order)), authentication);

        verify(notifications).notifyOnce(eq(order.getParticipant()), eq("logistics-arrived:" + order.getId()),
            eq("국내 입고 완료"), anyString(), eq("/mypage/orders/" + order.getId()));
        verify(notifications).notifyOnce(eq(order.getParticipant()),
            eq("second-payment:" + result.currentBatchId() + ":" + order.getId()),
            eq("2차금 안내"), anyString(), eq("/mypage/orders/" + order.getId()));
    }

    @Test
    void participantCanSubmitRecipientOnlyAfterArrivalAndCannotReadAnotherOrder() {
        GroupBuyOrder order = addOrders(1, 1).get(0);
        User participant = order.getParticipant();
        when(users.requireConfigured(authentication)).thenReturn(participant);
        var result = service.submitRecipient(order.getId(), new SecondPaymentService.RecipientRequest(
            DeliveryMethod.HOME, "TEST RECIPIENT", "00000000000", "00000", "TEST ADDRESS", "TEST UNIT", null, null, null), authentication);
        assertEquals(DeliveryMethod.HOME, result.deliveryMethod());
        assertTrue(shipmentsByOrder.get(order.getId()).hasValidRecipient());

        User stranger = new User("other@example.test", "Other", null, UserStatus.ACTIVE);
        ReflectionTestUtils.setField(stranger, "id", UUID.randomUUID());
        when(users.requireConfigured(authentication)).thenReturn(stranger);
        var failure = assertThrows(ResponseStatusException.class, () -> service.submitRecipient(order.getId(),
            new SecondPaymentService.RecipientRequest(DeliveryMethod.HOME, "TEST OTHER", "00000000000",
                "00000", "TEST ADDRESS", null, null, null, null), authentication));
        assertEquals(HttpStatus.NOT_FOUND, failure.getStatusCode());
    }

    @Test
    void cancelledOrderDoesNotExposeSecondPaymentOrAllowReceiptEligibility() {
        GroupBuyOrder order = addOrders(1, 1).get(0);
        ReflectionTestUtils.setField(order, "status", OrderStatus.CANCELLED);
        when(users.requireConfigured(authentication)).thenReturn(order.getParticipant());

        var view = service.participant(order.getId(), authentication);

        assertEquals(OrderStatus.CANCELLED, view.orderStatus());
        assertNull(view.payment());
    }

    @Test
    void equalAllocationDistributesSixtyThousandAcrossFiveParticipants() {
        List<GroupBuyOrder> eligible = addOrders(5, 1);
        var host = service.publish(groupId, request(60_000, AllocationMethod.EQUAL, eligible), authentication);
        assertEquals(5, host.payments().size());
        assertTrue(host.payments().stream().allMatch(payment -> payment.internationalShare() == 12_000));
        assertTrue(host.payments().stream().allMatch(payment -> payment.status() == SecondPaymentStatus.PENDING));
    }

    @Test
    void equalAllocationDistributesRemainderDeterministically() {
        List<GroupBuyOrder> eligible = addOrders(3, 1);
        var host = service.publish(groupId, request(10_001, AllocationMethod.EQUAL, eligible), authentication);
        assertEquals(List.of(3_334L, 3_334L, 3_333L),
            host.payments().stream().map(SecondPaymentService.PaymentView::internationalShare).toList());
        assertEquals(10_001L, host.payments().stream().mapToLong(SecondPaymentService.PaymentView::internationalShare).sum());
    }

    @Test
    void quantityWeightedAllocationAndManualAllocationKeepExactTotal() {
        List<GroupBuyOrder> weightedOrders = addOrders(3, 1, 2, 3);
        var weighted = service.publish(groupId, request(6_000, AllocationMethod.QUANTITY_WEIGHTED, weightedOrders), authentication);
        assertEquals(List.of(1_000L, 2_000L, 3_000L),
            weighted.payments().stream().map(SecondPaymentService.PaymentView::internationalShare).toList());

        savedPayments.clear();
        List<SecondPaymentService.Allocation> manual = List.of(
            new SecondPaymentService.Allocation(weightedOrders.get(0).getId(), 100),
            new SecondPaymentService.Allocation(weightedOrders.get(1).getId(), 300),
            new SecondPaymentService.Allocation(weightedOrders.get(2).getId(), 600));
        var corrected = service.publish(groupId, new SecondPaymentService.PublishRequest(1_000,
            AllocationMethod.MANUAL, manual, costs(weightedOrders), 72, "Carrier changed"), authentication);
        assertEquals(List.of(100L, 300L, 600L),
            corrected.payments().stream().map(SecondPaymentService.PaymentView::internationalShare).toList());
        assertEquals(1_000L, corrected.payments().stream().mapToLong(SecondPaymentService.PaymentView::internationalShare).sum());
        verify(batches).saveAndFlush(any(SecondPaymentBatch.class));
    }

    @Test
    void zeroAmountIsExplicitAndEnablesDeliveryWithoutAConfirmAction() {
        GroupBuyOrder order = addOrders(1, 1).get(0);
        var host = service.publish(groupId, request(0, AllocationMethod.EQUAL, List.of(order)), authentication);
        assertEquals(SecondPaymentStatus.NO_PAYMENT, host.payments().get(0).status());
        assertTrue(service.deliveryEligible(order.getId()));
        assertThrows(ResponseStatusException.class, () -> service.confirmPayment(order.getId(), authentication));
    }

    @Test
    void alreadyStartedLegacyShipmentsAreNotAddedToFirstSettlement() {
        List<GroupBuyOrder> participants = addOrders(2, 1);
        shipmentsByOrder.get(participants.get(0).getId()).startPreparing(Instant.now());

        var host = service.publish(groupId, request(1_000, AllocationMethod.EQUAL,
            participants), authentication);

        assertEquals(2, host.eligibleParticipants());
        assertEquals(2, host.payments().size());
        assertTrue(host.payments().stream().allMatch(SecondPaymentService.PaymentView::eligible));
    }

    @Test
    void onlyActuallyShippedLegacyOrdersAreExcludedFromFirstSettlement() {
        List<GroupBuyOrder> participants = addOrders(2, 1);
        shipmentsByOrder.get(participants.get(0).getId()).ship("CJ", "123", Instant.now());

        var host = service.publish(groupId, request(1_000, AllocationMethod.EQUAL,
            List.of(participants.get(1))), authentication);

        assertEquals(1, host.eligibleParticipants());
        assertEquals(List.of(participants.get(1).getId()),
            host.payments().stream().filter(SecondPaymentService.PaymentView::billingEligible)
                .map(SecondPaymentService.PaymentView::orderId).toList());
    }

    @Test
    void correctionKeepsPreviouslySettledOrdersThatHaveStartedShipping() {
        GroupBuyOrder order = addOrders(1, 1).get(0);
        service.publish(groupId, request(1_000, AllocationMethod.EQUAL, List.of(order)), authentication);
        shipmentsByOrder.get(order.getId()).startPreparing(Instant.now());
        var correction = new SecondPaymentService.PublishRequest(2_000, AllocationMethod.EQUAL, null,
            costs(List.of(order)), 72, "Shipping cost corrected");

        var corrected = service.publish(groupId, correction, authentication);

        assertEquals(1, corrected.eligibleParticipants());
        assertEquals(List.of(order.getId()),
            corrected.payments().stream().map(SecondPaymentService.PaymentView::orderId).toList());
        assertEquals(2_000, corrected.payments().get(0).internationalShare());
    }

    @Test
    void expiredPaymentCanStillBeManuallyConfirmedAfterCheckingTheBank() {
        GroupBuyOrder order = addOrders(1, 1).get(0);
        service.publish(groupId, request(1_000, AllocationMethod.EQUAL, List.of(order)), authentication);
        ReflectionTestUtils.setField(currentBatch, "paymentDeadline", Instant.now().minusSeconds(60));
        var confirmed = service.confirmPayment(order.getId(), authentication);
        assertEquals(SecondPaymentStatus.CONFIRMED, confirmed.status());
        assertTrue(service.deliveryEligible(order.getId()));
    }

    @Test
    void pendingRefundBlocksSecondPaymentConfirmation() {
        GroupBuyOrder order = addOrders(1, 1).get(0);
        service.publish(groupId, request(1_000, AllocationMethod.EQUAL, List.of(order)), authentication);
        when(refunds.existsByOrder_IdAndStatusIn(eq(order.getId()), anyCollection())).thenReturn(true);
        var host = service.host(groupId, authentication);
        assertEquals(0, host.eligibleParticipants());
        assertFalse(host.payments().get(0).billingEligible());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.confirmPayment(order.getId(), authentication)).getStatusCode());
    }

    @Test
    void onlyLeaderCanAdvanceLogisticsAndStagesCannotBeSkipped() {
        GroupBuyLogistics notStarted = new GroupBuyLogistics(group);
        when(logistics.lockByGroupBuyId(groupId)).thenReturn(Optional.of(notStarted));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.advanceLogistics(groupId, LogisticsStatus.ARRIVED, authentication)).getStatusCode());
        when(users.requireConfigured(authentication)).thenReturn(new User("stranger@example.test", "Other", null, UserStatus.ACTIVE));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
            () -> service.advanceLogistics(groupId, LogisticsStatus.EXTERNAL_ORDERED, authentication)).getStatusCode());
    }

    private List<GroupBuyOrder> addOrders(int count, int... quantities) {
        List<GroupBuyOrder> added = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            int quantity = quantities[Math.min(i - 1, quantities.length - 1)];
            User participant = new User("participant" + i + "@example.test", "Participant " + i, null, UserStatus.ACTIVE);
            ReflectionTestUtils.setField(participant, "id", UUID.fromString("00000000-0000-4000-8000-0000000000" + String.format("%02d", i)));
            GroupBuyOrder order = new GroupBuyOrder(group, participant, OrderStatus.CONFIRMED, BigDecimal.TEN);
            ReflectionTestUtils.setField(order, "id", UUID.fromString("00000000-0000-4000-8000-0000000001" + String.format("%02d", i)));
            Shipment shipment = new Shipment(order, ShipmentStatus.PREPARING);
            shipment.updateRecipient(DeliveryMethod.HOME, participant.getDisplayName(), "00000000000",
                "00000", "TEST ADDRESS", null, null, null, null);
            ordersById.put(order.getId(), order);
            shipmentsByOrder.put(order.getId(), shipment);
            OrderItem line = mock(OrderItem.class);
            when(line.getQuantity()).thenReturn(quantity);
            itemsByOrder.put(order.getId(), List.of(line));
            added.add(order);
        }
        return added;
    }

    private SecondPaymentService.PublishRequest request(long total, AllocationMethod method, List<GroupBuyOrder> eligible) {
        return new SecondPaymentService.PublishRequest(total, method, null, costs(eligible), 72, null);
    }

    private List<SecondPaymentService.OrderCost> costs(List<GroupBuyOrder> eligible) {
        return eligible.stream().map(order -> new SecondPaymentService.OrderCost(order.getId(), 0, List.of())).toList();
    }
}
