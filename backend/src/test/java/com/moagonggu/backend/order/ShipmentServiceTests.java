package com.moagonggu.backend.order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.RefundRequest;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.LogisticsStatus;
import com.moagonggu.backend.domain.enums.ShipmentStatus;
import com.moagonggu.backend.domain.enums.UserStatus;
import com.moagonggu.backend.domain.enums.DeliveryMethod;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.GroupBuyLogisticsRepository;
import com.moagonggu.backend.repository.OrderItemRepository;
import com.moagonggu.backend.repository.RefundRequestRepository;
import com.moagonggu.backend.repository.ShipmentRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class ShipmentServiceTests {
    private final GroupBuyOrderRepository orders = mock(GroupBuyOrderRepository.class);
    private final GroupBuyRepository groups = mock(GroupBuyRepository.class);
    private final OrderItemRepository items = mock(OrderItemRepository.class);
    private final ShipmentRepository shipments = mock(ShipmentRepository.class);
    private final RefundRequestRepository refunds = mock(RefundRequestRepository.class);
    private final GroupBuyLogisticsRepository logistics = mock(GroupBuyLogisticsRepository.class);
    private final SecondPaymentService secondPayments = mock(SecondPaymentService.class);
    private final CurrentUserResolver users = mock(CurrentUserResolver.class);
    private final MemberNotificationService notifications = mock(MemberNotificationService.class);
    private final Authentication authentication = mock(Authentication.class);
    private final UUID orderId = UUID.randomUUID();
    private final UUID groupId = UUID.randomUUID();
    private final User leader = new User("leader@example.test", "Leader", null, UserStatus.ACTIVE);
    private final User participant = new User("participant@example.test", "Participant", null, UserStatus.ACTIVE);
    private GroupBuy group;
    private GroupBuyOrder order;
    private Shipment shipment;
    private ShipmentService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(leader, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(participant, "id", UUID.randomUUID());
        group = new GroupBuy("Group", null, leader, GroupBuyStatus.CLOSED,
            Instant.now().minusSeconds(3600), Instant.now().minusSeconds(60), GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group, "id", groupId);
        order = new GroupBuyOrder(group, participant, OrderStatus.CONFIRMED, BigDecimal.TEN);
        ReflectionTestUtils.setField(order, "id", orderId);
        shipment = new Shipment(order, "TEST PARTICIPANT", "00000000000", "00000",
            "TEST ADDRESS", null, ShipmentStatus.PREPARING);
        when(users.requireConfigured(authentication)).thenReturn(leader);
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        when(orders.lockById(orderId)).thenReturn(Optional.of(order));
        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        when(orders.findByGroupBuy_IdOrderByCreatedAtDesc(groupId)).thenReturn(List.of(order));
        when(items.findByOrder_IdOrderByProduct_IdAsc(orderId)).thenReturn(List.of());
        when(shipments.findByOrder_Id(orderId)).thenReturn(Optional.of(shipment));
        when(refunds.existsByOrder_IdAndStatusIn(eq(orderId), anyList())).thenReturn(false);
        var groupLogistics = mock(com.moagonggu.backend.domain.GroupBuyLogistics.class);
        when(groupLogistics.getStatus()).thenReturn(LogisticsStatus.ARRIVED);
        when(logistics.findByGroupBuyId(groupId)).thenReturn(Optional.of(groupLogistics));
        when(secondPayments.deliveryEligible(orderId)).thenReturn(true);
        service = new ShipmentService(orders, groups, items, shipments, refunds, users, logistics, secondPayments, notifications);
    }

    @Test
    void carrierMustMatchDeliveryMethod() {
        shipment.updateRecipient(DeliveryMethod.CU_HALF, "TEST PARTICIPANT", "00000000000", null, null, null,
            "CU TEST STORE", "TEST STORE ADDRESS", "TEST-STORE-1");
        shipment.startPreparing(Instant.now());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
            () -> service.ship(orderId, "CJ_LOGISTICS", "000000", authentication)).getStatusCode());
        assertEquals("CU_POST", service.ship(orderId, "CU_POST", "000000", authentication).carrier());
    }

    @Test
    void unpaidOrderCannotStartDelivery() {
        ReflectionTestUtils.setField(order, "status", OrderStatus.PENDING);
        var failure = assertThrows(ResponseStatusException.class, () -> service.startPreparing(orderId, authentication));
        assertEquals(HttpStatus.CONFLICT, failure.getStatusCode());
        assertNull(shipment.getPreparingAt());
    }

    @Test
    void confirmedOrderCanStartPreparationEvenWhenRecruitmentHasEnded() {
        var result = service.startPreparing(orderId, authentication);
        assertEquals(ShipmentStatus.PREPARING, result.status());
        assertTrue(result.canShip());
        assertTrue(result.preparingAt() != null);
        verify(orders).lockById(orderId);
    }

    @Test
    void shipmentMovesForwardAndRejectsReverseOrDuplicateTransitions() {
        service.startPreparing(orderId, authentication);
        var shipped = service.ship(orderId, "  CJ대한통운  ", "  123  ", authentication);
        assertEquals(ShipmentStatus.SHIPPED, shipped.status());
        assertEquals("CJ대한통운", shipped.carrier());
        assertEquals("123", shipped.trackingNumber());
        var delivered = service.deliver(orderId, authentication);
        assertEquals(ShipmentStatus.DELIVERED, delivered.status());
        assertEquals(OrderStatus.COMPLETED, delivered.orderStatus());
        assertEquals(OrderStatus.COMPLETED, order.getStatus());
        assertTrue(delivered.deliveredAt() != null);
        assertThrows(ResponseStatusException.class, () -> service.deliver(orderId, authentication));
        assertThrows(ResponseStatusException.class,
            () -> service.ship(orderId, "CJ대한통운", "456", authentication));
    }

    @Test
    void secondPaymentMustStillBeEligibleWhenDeliveryCompletes() {
        service.startPreparing(orderId, authentication);
        service.ship(orderId, "CJ대한통운", "123", authentication);
        when(secondPayments.deliveryEligible(orderId)).thenReturn(false);

        var failure = assertThrows(ResponseStatusException.class,
            () -> service.deliver(orderId, authentication));

        assertEquals(HttpStatus.CONFLICT, failure.getStatusCode());
        assertEquals(OrderStatus.CONFIRMED, order.getStatus());
        assertEquals(ShipmentStatus.SHIPPED, shipment.getStatus());
    }

    @Test
    void aLegacyDeliveredOrderCanBeReconciledIndividuallyAfterAllChecksPass() {
        ReflectionTestUtils.setField(shipment, "status", ShipmentStatus.DELIVERED);
        ReflectionTestUtils.setField(shipment, "deliveredAt", Instant.now().minusSeconds(60));
        assertTrue(service.listForGroup(groupId, authentication).get(0).canCompleteTransaction());

        var reconciled = service.deliver(orderId, authentication);

        assertEquals(OrderStatus.COMPLETED, reconciled.orderStatus());
        assertFalse(reconciled.canCompleteTransaction());
        verify(notifications).notifyOnce(eq(participant), eq("review-delivery-complete:" + orderId + ":participant"),
            eq("배송이 완료됐어요"),
            eq("수령 확인 전에는 리뷰를 작성할 수 없습니다. 수령 확인 시각부터 14일 안에 공구장 리뷰를 작성할 수 있어요."),
            eq("/mypage/orders/" + orderId));
        verify(notifications).notifyOnce(eq(leader), eq("review-delivery-complete:" + orderId + ":leader"),
            eq("배송이 완료됐어요"),
            eq("참여자가 수령 확인하기 전에는 리뷰를 작성할 수 없습니다. 참여자의 수령 확인 시각부터 14일 안에 참여자 리뷰를 작성할 수 있어요."),
            eq("/mypage/hosted/" + groupId + "/orders/" + orderId));
        verify(notifications, never()).notifyOnce(eq(participant), eq("review-available:" + orderId + ":participant"),
            any(), any(), any());
    }

    @Test
    void shippingRequiresCarrierAndTrackingNumber() {
        service.startPreparing(orderId, authentication);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
            () -> service.ship(orderId, "CJ대한통운", "  ", authentication)).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.deliver(orderId, authentication)).getStatusCode());
    }

    @Test
    void trackingCanBeCorrectedDuringShippingOnly() {
        service.startPreparing(orderId, authentication);
        service.ship(orderId, "CJ대한통운", "123", authentication);
        var updated = service.ship(orderId, "한진택배", "987654321", authentication);
        assertEquals(ShipmentStatus.SHIPPED, updated.status());
        assertEquals("한진택배", updated.carrier());
        assertEquals("987654321", updated.trackingNumber());
        assertTrue(updated.canDeliver());
        verify(notifications, org.mockito.Mockito.times(1)).notifyOnce(eq(participant),
            eq("shipment-shipped:" + orderId), eq("주문 상품 발송"),
            org.mockito.ArgumentMatchers.contains("123"), eq("/mypage/orders/" + orderId));
    }

    @Test
    void anotherGroupLeaderCannotChangeDelivery() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
            () -> service.startPreparing(orderId, authentication)).getStatusCode());
    }

    @Test
    void activeRefundBlocksDelivery() {
        when(refunds.existsByOrder_IdAndStatusIn(eq(orderId), anyList())).thenReturn(true);
        var failure = assertThrows(ResponseStatusException.class,
            () -> service.startPreparing(orderId, authentication));
        assertEquals(HttpStatus.CONFLICT, failure.getStatusCode());
        assertFalse(service.findMine(orderId, asParticipant()).canPrepare());
    }

    @Test
    void cancelledAndRefundedOrdersCannotStartDelivery() {
        for (OrderStatus status : List.of(OrderStatus.CANCELLED, OrderStatus.COMPLETED)) {
            ReflectionTestUtils.setField(order, "status", status);
            assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.startPreparing(orderId, authentication)).getStatusCode());
        }
    }

    @Test
    void participantCanReadOnlyTheirOwnShipmentAndMissingShipmentIsRepresentedNormally() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        var present = service.findMine(orderId, authentication);
        assertNull(present.status());
        when(users.requireConfigured(authentication)).thenReturn(leader);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> service.findMine(orderId, authentication)).getStatusCode());
        when(users.requireConfigured(authentication)).thenReturn(participant);
        when(shipments.findByOrder_Id(orderId)).thenReturn(Optional.empty());
        var missing = service.findMine(orderId, authentication);
        assertNull(missing.status());
        assertNull(missing.carrier());
    }

    @Test
    void participantConfirmsDeliveredOrderWithoutChangingDeliveryOrOrderStatus() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        ReflectionTestUtils.setField(order, "status", OrderStatus.COMPLETED);
        shipment.deliver(Instant.now().minusSeconds(60));

        var result = service.confirmReceipt(orderId, authentication);

        assertTrue(result.receiptConfirmedAt() != null);
        assertEquals(shipment.getReceiptConfirmedAt(), result.receiptConfirmedAt());
        assertEquals(OrderStatus.COMPLETED, order.getStatus());
        assertEquals(ShipmentStatus.DELIVERED, shipment.getStatus());
        verify(notifications).notifyOnce(eq(participant), eq("review-available:" + orderId + ":participant"),
            eq("수령 확인이 완료되어 리뷰를 작성할 수 있어요"),
            eq("수령 확인 시각부터 14일 안에 공구장 리뷰를 남겨 주세요."),
            eq("/mypage/orders/" + orderId));
        verify(notifications).notifyOnce(eq(leader), eq("review-available:" + orderId + ":leader"),
            eq("수령 확인이 완료되어 리뷰를 작성할 수 있어요"),
            eq("참여자의 수령 확인 시각부터 14일 안에 참여자 리뷰를 남겨 주세요."),
            eq("/mypage/hosted/" + groupId + "/orders/" + orderId));
        verify(orders).lockById(orderId);
    }

    @Test
    void anotherUserCannotConfirmReceipt() {
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> service.confirmReceipt(orderId, authentication)).getStatusCode());
        assertNull(shipment.getReceiptConfirmedAt());
    }

    @Test
    void receiptConfirmationRequiresCompletedOrderAndDeliveredShipmentWithTimestamp() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.confirmReceipt(orderId, authentication)).getStatusCode());
        ReflectionTestUtils.setField(order, "status", OrderStatus.COMPLETED);
        shipment.ship("CJ대한통운", "123", Instant.now());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.confirmReceipt(orderId, authentication)).getStatusCode());
        ReflectionTestUtils.setField(shipment, "status", ShipmentStatus.DELIVERED);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.confirmReceipt(orderId, authentication)).getStatusCode());
        assertNull(shipment.getReceiptConfirmedAt());
    }

    @Test
    void refundBlocksReceiptConfirmation() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        ReflectionTestUtils.setField(order, "status", OrderStatus.COMPLETED);
        shipment.deliver(Instant.now().minusSeconds(60));
        when(refunds.existsByOrder_IdAndStatusIn(eq(orderId), anyList())).thenReturn(true);

        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.confirmReceipt(orderId, authentication)).getStatusCode());
        assertNull(shipment.getReceiptConfirmedAt());
    }

    @Test
    void repeatedReceiptConfirmationPreservesOriginalTimestamp() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        ReflectionTestUtils.setField(order, "status", OrderStatus.COMPLETED);
        shipment.deliver(Instant.now().minusSeconds(60));

        Instant first = service.confirmReceipt(orderId, authentication).receiptConfirmedAt();
        Instant second = service.confirmReceipt(orderId, authentication).receiptConfirmedAt();

        assertEquals(first, second);
        verify(orders, org.mockito.Mockito.times(2)).lockById(orderId);
    }

    @Test
    void duplicatePreparationAndInvalidTrackingCharactersAreRejected() {
        service.startPreparing(orderId, authentication);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.startPreparing(orderId, authentication)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
            () -> service.ship(orderId, "CJ\n대한통운", "123", authentication)).getStatusCode());
    }

    private Authentication asParticipant() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        return authentication;
    }
}
