package com.moagonggu.backend.order;

import static com.moagonggu.backend.order.OrderDtos.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.OrderItem;
import com.moagonggu.backend.domain.Product;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.OrderItemRepository;
import com.moagonggu.backend.repository.ProductRepository;
import com.moagonggu.backend.repository.ShipmentRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.HashMap;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

class OrderServiceTests {
    private final GroupBuyRepository groups = mock(GroupBuyRepository.class);
    private final GroupBuyOrderRepository orders = mock(GroupBuyOrderRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final OrderItemRepository items = mock(OrderItemRepository.class);
    private final ShipmentRepository shipments = mock(ShipmentRepository.class);
    private final CurrentUserResolver users = mock(CurrentUserResolver.class);
    private final MemberNotificationService notifications = mock(MemberNotificationService.class);
    private final OrderService service = new OrderService(groups, orders, products, items, shipments, users, notifications);
    private final UUID groupId = UUID.randomUUID();
    private final UUID participantId = UUID.randomUUID();
    private final UUID product1Id = UUID.randomUUID();
    private final UUID product2Id = UUID.randomUUID();
    private final UUID leaderId = UUID.randomUUID();
    private final User participant = mock(User.class);
    private final User leader = mock(User.class);
    private final GroupBuy group = mock(GroupBuy.class);
    private final Product product1 = mock(Product.class);
    private final Product product2 = mock(Product.class);
    private final Authentication authentication = mock(Authentication.class);

    @BeforeEach
    void setup() {
        when(participant.getId()).thenReturn(participantId);
        when(leader.getId()).thenReturn(leaderId);
        when(group.getId()).thenReturn(groupId);
        when(group.getBankAccount()).thenReturn("0000000000");
        when(group.getPaymentHours()).thenReturn(24);
        when(group.getTitle()).thenReturn("공구");
        when(group.getLeader()).thenReturn(leader);
        when(group.getStatus()).thenReturn(GroupBuyStatus.RECRUITING);
        when(group.getRecruitmentStartsAt()).thenReturn(Instant.now().minusSeconds(60));
        when(group.getRecruitmentEndsAt()).thenReturn(Instant.now().plusSeconds(3600));
        when(product1.getId()).thenReturn(product1Id);
        when(product1.getGroupBuy()).thenReturn(group);
        when(product1.getName()).thenReturn("상품 A");
        when(product1.getUnitPrice()).thenReturn(new BigDecimal("12.50"));
        when(product1.getImageUrl()).thenReturn(null);
        when(product1.getAvailableQuantity()).thenReturn(5);
        when(product2.getId()).thenReturn(product2Id);
        when(product2.getGroupBuy()).thenReturn(group);
        when(product2.getName()).thenReturn("상품 B");
        when(product2.getUnitPrice()).thenReturn(new BigDecimal("20.00"));
        when(product2.getImageUrl()).thenReturn(null);
        when(product2.getAvailableQuantity()).thenReturn(3);
        when(users.requireConfigured(authentication)).thenReturn(participant);
        when(groups.lockActiveById(groupId)).thenReturn(Optional.of(group));
        when(orders.findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(groupId, participantId,OrderStatus.CANCELLED)).thenReturn(Optional.empty());
        when(products.lockAllByIdInOrderById(anyCollection())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            List<UUID> ids = invocation.getArgument(0);
            return ids.contains(product2Id) ? List.of(product1, product2) : List.of(product1);
        });
        when(orders.save(any(GroupBuyOrder.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(items.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(shipments.save(any(Shipment.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createsSingleProductOrderAndCalculatesServerTotal() {
        UUID orderId = UUID.randomUUID();
        when(orders.save(any(GroupBuyOrder.class))).thenAnswer(invocation -> {
            GroupBuyOrder order = invocation.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(order, "id", orderId);
            return order;
        });
        OrderResponse result = service.create(groupId, request(List.of(new ItemRequest(product1Id, 2))), authentication);

        assertEquals(new BigDecimal("25.00"), result.totalAmount());
        assertEquals(new BigDecimal("25.00"), result.items().get(0).totalAmount());
        assertEquals(OrderStatus.PENDING, result.status());
        verify(product1).reserve(2);
        verify(orders).save(argThat(order -> order.getTotalAmount().compareTo(new BigDecimal("25.00")) == 0));
        verify(shipments).save(any(Shipment.class));
        verify(notifications).notifyOnce(leader, "order-created:" + orderId,
            "새로운 주문서가 등록됐어요", "공구명: 공구 · 새 주문서를 확인해 주세요.",
            "/mypage/hosted/" + groupId + "/orders/" + orderId);
    }

    @Test
    void createsMultipleProductsAndCalculatesCombinedAmount() {
        OrderResponse result = service.create(groupId,
            request(List.of(new ItemRequest(product1Id, 2), new ItemRequest(product2Id, 3))), authentication);

        assertEquals(new BigDecimal("85.00"), result.totalAmount());
        assertEquals(2, result.items().size());
        verify(products).lockAllByIdInOrderById(argThat(ids -> ids.size() == 2));
        verify(product1).reserve(2);
        verify(product2).reserve(3);
    }

    @Test
    void preventsTheHostFromOrderingTheirOwnGroup() {
        when(participant.getId()).thenReturn(leaderId);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
            () -> service.create(groupId, request(List.of(new ItemRequest(product1Id, 1))), authentication)).getStatusCode());
        verifyNoInteractions(products);
    }

    @Test
    void rejectsProductsOutsideTheGroupAndInvalidQuantities() {
        Product foreignProduct = mock(Product.class);
        when(foreignProduct.getId()).thenReturn(product1Id);
        when(foreignProduct.getGroupBuy()).thenReturn(mock(GroupBuy.class));
        when(products.lockAllByIdInOrderById(anyCollection())).thenReturn(List.of(foreignProduct));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
            () -> service.create(groupId, request(List.of(new ItemRequest(product1Id, 1))), authentication)).getStatusCode());

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
            () -> service.create(groupId, request(List.of(new ItemRequest(product1Id, 0))), authentication)).getStatusCode());
    }

    @Test
    void rejectsClosedOrExpiredGroups() {
        when(group.getStatus()).thenReturn(GroupBuyStatus.CLOSED);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.create(groupId, request(List.of(new ItemRequest(product1Id, 1))), authentication)).getStatusCode());

        when(group.getStatus()).thenReturn(GroupBuyStatus.RECRUITING);
        when(group.getRecruitmentEndsAt()).thenReturn(Instant.now().minusSeconds(1));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.create(groupId, request(List.of(new ItemRequest(product1Id, 1))), authentication)).getStatusCode());
    }

    @Test
    void reportsCurrentInventoryWhenStockIsInsufficient() {
        when(product1.getAvailableQuantity()).thenReturn(0);
        StockUnavailableException exception = assertThrows(StockUnavailableException.class,
            () -> service.create(groupId, request(List.of(new ItemRequest(product1Id, 1))), authentication));
        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals(product1Id, exception.getProductId());
        assertEquals(0, exception.getAvailableQuantity());
        verify(orders, never()).save(any());
    }

    @Test
    void rejectsPartialMultiProductOrdersAndAmountsOutsideDatabasePrecision() {
        when(product2.getAvailableQuantity()).thenReturn(0);
        assertThrows(StockUnavailableException.class, () -> service.create(groupId,
            request(List.of(new ItemRequest(product1Id, 1), new ItemRequest(product2Id, 1))), authentication));
        verify(orders, never()).save(any());

        when(product1.getUnitPrice()).thenReturn(new BigDecimal("9999999999.99"));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> service.create(groupId,
            request(List.of(new ItemRequest(product1Id, 2))), authentication)).getStatusCode());
        verify(orders, never()).save(any());
    }

    @Test
    void locksTheGroupAndProductsBeforeAllocatingInventory() throws Exception {
        assertEquals(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE,
            com.moagonggu.backend.repository.GroupBuyRepository.class
                .getMethod("lockActiveById", UUID.class).getAnnotation(org.springframework.data.jpa.repository.Lock.class).value());
        assertEquals(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE,
            ProductRepository.class.getMethod("lockAllByIdInOrderById", java.util.Collection.class)
                .getAnnotation(org.springframework.data.jpa.repository.Lock.class).value());
        assertNotNull(OrderService.class.getMethod("create", UUID.class, CreateRequest.class, Authentication.class)
            .getAnnotation(org.springframework.transaction.annotation.Transactional.class));
    }

    @Test
    void anotherMembersOrderCannotBeRead() {
        UUID orderId = UUID.randomUUID();
        when(orders.findByIdAndParticipant_Id(orderId, participantId)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> service.findMine(orderId, authentication)).getStatusCode());
        verify(orders).findByIdAndParticipant_Id(orderId, participantId);
    }

    @Test
    void existingCancelledOrderIsReturnedByGroupWithoutFilteringOrReservingAgain() {
        var order=paymentOrder(null);order.cancelPayment("Legacy cancellation",Instant.now());
        when(orders.findFirstByGroupBuy_IdAndParticipant_IdOrderByCreatedAtDescIdDesc(groupId,participantId)).thenReturn(Optional.of(order));
        var result=service.findMineForGroup(groupId,authentication).orElseThrow();
        assertEquals(order.getId(),result.id());assertEquals(OrderStatus.CANCELLED,result.status());
        assertEquals(2,result.items().size());assertEquals(BigDecimal.TEN,result.totalAmount());
        assertEquals("Legacy cancellation",result.cancellationReason());
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,
            () -> service.create(groupId,request(List.of(new ItemRequest(product1Id,1))),authentication)).getStatusCode());
        verify(product1,never()).reserve(anyInt());
    }

    @Test
    void participantGroupLookupCannotReturnAnotherParticipantsOrder() {
        when(orders.findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(groupId,participantId,OrderStatus.CANCELLED)).thenReturn(Optional.empty());
        assertTrue(service.findMineForGroup(groupId,authentication).isEmpty());
        verify(orders).findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(groupId,participantId,OrderStatus.CANCELLED);
        verifyNoInteractions(items,shipments);
    }

    @Test
    void leaderReadsAllStatusesAndOrderDetailButOtherLeaderIsRejected() {
        var pending=paymentOrder(null);var confirmed=paymentOrder(Instant.now());confirmed.confirmPayment();
        var cancelled=paymentOrder(null);cancelled.cancelPayment("Reason",Instant.now());
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        when(orders.findByGroupBuy_IdOrderByCreatedAtDesc(groupId)).thenReturn(List.of(pending,confirmed,cancelled));
        when(orders.findById(pending.getId())).thenReturn(Optional.of(pending));
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ResponseStatusException.class,()->service.leaderOrders(groupId,authentication)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ResponseStatusException.class,()->service.leaderOrder(groupId,pending.getId(),authentication)).getStatusCode());
        when(users.requireConfigured(authentication)).thenReturn(leader);
        assertEquals(List.of(OrderStatus.PENDING,OrderStatus.CONFIRMED,OrderStatus.CANCELLED),service.leaderOrders(groupId,authentication).stream().map(OrderResponse::status).toList());
        assertEquals(pending.getId(),service.leaderOrder(groupId,pending.getId(),authentication).id());
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ResponseStatusException.class,()->service.leaderOrder(UUID.randomUUID(),pending.getId(),authentication)).getStatusCode());
    }

    @Test
    void sameRetryReturnsExistingOrderWithoutReservingTwice() {
        GroupBuyOrder existing = mock(GroupBuyOrder.class);
        OrderItem existingItem = mock(OrderItem.class);
        Shipment existingAddress = mock(Shipment.class);
        when(existing.getId()).thenReturn(UUID.randomUUID());
        when(existing.getGroupBuy()).thenReturn(group);
        when(existing.getParticipant()).thenReturn(participant);
        when(existing.getStatus()).thenReturn(OrderStatus.PENDING);
        when(existing.getTotalAmount()).thenReturn(new BigDecimal("12.50"));
        when(existingItem.getProduct()).thenReturn(product1);
        when(existingItem.getQuantity()).thenReturn(1);
        when(existingItem.getUnitPrice()).thenReturn(new BigDecimal("12.50"));
        when(existingAddress.getRecipientName()).thenReturn("받는 사람");
        when(existingAddress.getRecipientPhone()).thenReturn("00000000000");
        when(existingAddress.getPostalCode()).thenReturn("00000");
        when(existingAddress.getAddressLine1()).thenReturn("TEST ADDRESS");
        when(existingAddress.getAddressLine2()).thenReturn(null);
        when(orders.findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(groupId, participantId,OrderStatus.CANCELLED)).thenReturn(Optional.of(existing));
        when(items.findByOrder_IdOrderByProduct_IdAsc(existing.getId())).thenReturn(List.of(existingItem));
        when(shipments.findByOrder_Id(existing.getId())).thenReturn(Optional.of(existingAddress));

        OrderResponse result = service.create(groupId, request(List.of(new ItemRequest(product1Id, 1))), authentication);

        assertEquals(existing.getId(), result.id());
        verifyNoInteractions(products);
        verify(orders, never()).save(any());
    }

    @Test
    void bankMustBeConfiguredBeforeNewReservations() {
        when(group.getBankAccount()).thenReturn(null);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.create(groupId, request(List.of(new ItemRequest(product1Id,1))), authentication)).getStatusCode());
        verifyNoInteractions(products);
    }

    @Test
    void onlyLeaderCanReadOrChangeBankAndReadGroupOrders() {
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        var bank = new OrderService.BankRequest("TEST BANK","0000000000","TEST HOLDER",24);
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ResponseStatusException.class,() -> service.configureBank(groupId,bank,authentication)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ResponseStatusException.class,() -> service.readBank(groupId,authentication)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ResponseStatusException.class,() -> service.leaderOrders(groupId,authentication)).getStatusCode());
        when(users.requireConfigured(authentication)).thenReturn(leader);
        service.configureBank(groupId,bank,authentication);
        verify(group).configureBank("TEST BANK","0000000000","TEST HOLDER",24);
        service.readBank(groupId,authentication);
        service.leaderOrders(groupId,authentication);
    }

    private GroupBuyOrder paymentOrder(Instant snapshotTime) {
        GroupBuyOrder order=spy(new GroupBuyOrder(group,participant,OrderStatus.PENDING,BigDecimal.TEN));
        doReturn(UUID.randomUUID()).when(order).getId();
        if (snapshotTime!=null) order.snapshotPayment(snapshotTime);
        when(orders.lockById(order.getId())).thenReturn(Optional.of(order));
        var lines=List.of(new OrderItem(order,product1,2,BigDecimal.ONE),new OrderItem(order,product2,1,BigDecimal.ONE));
        when(items.findByOrder_IdOrderByProduct_IdAsc(order.getId())).thenReturn(lines);
        Shipment address=mock(Shipment.class);
        when(shipments.findByOrder_Id(order.getId())).thenReturn(Optional.of(address));
        return order;
    }

    @Test
    void snapshotKeepsBankAndProductDetailsAfterChanges() {
        when(group.getBankName()).thenReturn("Original bank");
        when(group.getBankHolder()).thenReturn("Original holder");
        var order=paymentOrder(Instant.now());
        when(group.getBankAccount()).thenReturn("9999999999");
        assertEquals("0000000000",order.getBankAccount());
        assertEquals("Original bank",order.getBankName());
        var line=new OrderItem(order,product1,1,BigDecimal.ONE);
        when(product1.getName()).thenReturn("Changed");
        when(product1.getImageUrl()).thenReturn("changed.png");
        assertEquals("상품 A",line.getSnapshotName());
        assertNull(line.getSnapshotImage());
    }

    @Test
    void onlyLeaderConfirmsAndDuplicateConfirmationIsRejected() {
        var order=paymentOrder(Instant.now());
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ResponseStatusException.class,() -> service.confirm(order.getId(),authentication)).getStatusCode());
        when(users.requireConfigured(authentication)).thenReturn(leader);
        assertEquals(OrderStatus.CONFIRMED,service.confirm(order.getId(),authentication).status());
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,() -> service.confirm(order.getId(),authentication)).getStatusCode());
        service.expire(order.getId());
        verify(product1,never()).release(anyInt());
    }

    @Test
    void expiredMultiProductOrderReleasesExactlyOnceAndCannotBeConfirmed() {
        var order=paymentOrder(Instant.now().minusSeconds(90000));
        service.expire(order.getId()); service.expire(order.getId());
        assertEquals(OrderStatus.CANCELLED,order.getStatus());
        verify(product1,times(1)).release(2); verify(product2,times(1)).release(1);
        when(users.requireConfigured(authentication)).thenReturn(leader);
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,() -> service.confirm(order.getId(),authentication)).getStatusCode());
    }

    @Test
    void legacyAndNotYetExpiredOrdersArePreserved() {
        var legacy=paymentOrder(null); service.expire(legacy.getId());
        assertEquals(OrderStatus.PENDING,legacy.getStatus());
        var current=paymentOrder(Instant.now()); service.expire(current.getId());
        assertEquals(OrderStatus.PENDING,current.getStatus());
        verify(product1,never()).release(anyInt());
    }

    @Test
    void latePaymentCannotWinBeforeExpiryJobRuns() {
        var order=paymentOrder(Instant.now().minusSeconds(90000));
        when(users.requireConfigured(authentication)).thenReturn(leader);
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,() -> service.confirm(order.getId(),authentication)).getStatusCode());
        assertEquals(OrderStatus.PENDING,order.getStatus());
    }

    @Test
    void participantCancellationCannotReleaseConfirmedOrCancelledStockTwice() {
        var order=paymentOrder(Instant.now());
        service.cancel(order.getId(),authentication);
        assertThrows(ResponseStatusException.class,() -> service.cancel(order.getId(),authentication));
        verify(product1,times(1)).release(2);
        var confirmed=paymentOrder(Instant.now()); confirmed.confirmPayment();
        assertThrows(ResponseStatusException.class,() -> service.cancel(confirmed.getId(),authentication));
    }

    @Test
    void leaderCancelsLegacyPendingImmediatelyAndRecordsReasonAndTimeOnce() {
        var order=paymentOrder(null);
        when(users.requireConfigured(authentication)).thenReturn(leader);
        Instant before=Instant.now();
        var response=service.leaderCancel(order.getId(),new LeaderCancelRequest("  모집 수량 조정  "),authentication);
        assertEquals(OrderStatus.CANCELLED,response.status());
        assertEquals("모집 수량 조정",response.cancellationReason());
        assertFalse(response.cancelledAt().isBefore(before));
        assertNull(order.getPaymentDeadline());
        assertEquals(BigDecimal.TEN,order.getTotalAmount());
        assertThrows(ResponseStatusException.class,() -> service.leaderCancel(order.getId(),new LeaderCancelRequest("Repeated"),authentication));
        service.expire(order.getId());
        verify(product1,times(1)).release(2); verify(product2,times(1)).release(1);
        assertEquals("모집 수량 조정",order.getCancellationReason());
        verify(orders,never()).delete(any());
    }

    @Test
    void otherLeaderCannotCancelAndInvalidReasonCannotRelease() {
        var order=paymentOrder(null);
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ResponseStatusException.class,
            () -> service.leaderCancel(order.getId(),new LeaderCancelRequest("Reason"),authentication)).getStatusCode());
        when(users.requireConfigured(authentication)).thenReturn(leader);
        for (String reason:List.of(" ","x".repeat(501))) assertEquals(HttpStatus.BAD_REQUEST,
            assertThrows(ResponseStatusException.class,() -> service.leaderCancel(order.getId(),new LeaderCancelRequest(reason),authentication)).getStatusCode());
        assertEquals(OrderStatus.PENDING,order.getStatus());
        verify(product1,never()).release(anyInt());
    }

    @Test
    void manualCancelAndConfirmAndExpiryRespectEachOthersTerminalStates() {
        when(users.requireConfigured(authentication)).thenReturn(leader);
        var confirmed=paymentOrder(Instant.now());
        service.confirm(confirmed.getId(),authentication);
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,
            () -> service.leaderCancel(confirmed.getId(),new LeaderCancelRequest("Reason"),authentication)).getStatusCode());
        service.expire(confirmed.getId());
        verify(product1,never()).release(anyInt());

        var manual=paymentOrder(Instant.now());
        service.leaderCancel(manual.getId(),new LeaderCancelRequest("Manual"),authentication);
        assertThrows(ResponseStatusException.class,() -> service.confirm(manual.getId(),authentication));
        service.expire(manual.getId());
        verify(product1,times(1)).release(2);

        var expired=paymentOrder(Instant.now().minusSeconds(90000));
        service.expire(expired.getId());
        assertThrows(ResponseStatusException.class,() -> service.leaderCancel(expired.getId(),new LeaderCancelRequest("Manual"),authentication));
        assertThrows(ResponseStatusException.class,() -> service.confirm(expired.getId(),authentication));
        assertEquals("입금 기한 경과 자동 취소",expired.getCancellationReason());
        verify(product1,times(2)).release(2);
    }

    @Test
    void confirmationAndExpiryShareTheTransactionalOrderLock() throws Exception {
        assertEquals(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE,
            GroupBuyOrderRepository.class.getMethod("lockById",UUID.class).getAnnotation(org.springframework.data.jpa.repository.Lock.class).value());
        for (String method:List.of("confirm","cancel")) assertNotNull(OrderService.class.getMethod(method,UUID.class,Authentication.class).getAnnotation(org.springframework.transaction.annotation.Transactional.class));
        assertNotNull(OrderService.class.getMethod("expire",UUID.class).getAnnotation(org.springframework.transaction.annotation.Transactional.class));
        assertNotNull(OrderService.class.getMethod("leaderCancel",UUID.class,LeaderCancelRequest.class,Authentication.class).getAnnotation(org.springframework.transaction.annotation.Transactional.class));
    }

    @Test
    void orderCanBeCreatedBeforeTheParticipantSubmitsDeliveryInformation() {
        OrderResponse result = service.create(groupId,
            new CreateRequest(List.of(new ItemRequest(product1Id, 1)), null, null, null, null, null), authentication);

        assertNull(result.shippingAddress());
        verify(shipments).save(argThat(shipment -> shipment.getRecipientName() == null
            && shipment.getRecipientPhone() == null && shipment.getPostalCode() == null));
        verify(product1).reserve(1);
    }

    private static CreateRequest request(List<ItemRequest> items) {
        return new CreateRequest(items, "TEST RECIPIENT", "00000000000", "00000", "TEST ADDRESS", null);
    }

    @Test
    void cancelledOrderCanBeReorderedWithNewKeyWhileRetriesKeepOriginalHistory(){
        var stored=new java.util.LinkedHashMap<UUID,GroupBuyOrder>();var lines=new HashMap<UUID,List<OrderItem>>();var addresses=new HashMap<UUID,Shipment>();
        when(orders.findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(groupId,participantId,OrderStatus.CANCELLED))
            .thenAnswer(call->stored.values().stream().filter(o->o.getStatus()!=OrderStatus.CANCELLED).findFirst());
        when(orders.findFirstByGroupBuy_IdAndParticipant_IdOrderByCreatedAtDescIdDesc(groupId,participantId))
            .thenAnswer(call->stored.values().stream().reduce((first,second)->second));
        when(orders.findByParticipant_IdAndRequestKey(eq(participantId),any()))
            .thenAnswer(call->stored.values().stream().filter(o->java.util.Objects.equals(o.getRequestKey(),call.getArgument(1))).findFirst());
        when(orders.save(any())).thenAnswer(call->{GroupBuyOrder order=call.getArgument(0);org.springframework.test.util.ReflectionTestUtils.setField(order,"id",UUID.randomUUID());stored.put(order.getId(),order);return order;});
        when(items.saveAll(any())).thenAnswer(call->{List<OrderItem> value=call.getArgument(0);lines.put(value.get(0).getOrder().getId(),value);return value;});
        when(shipments.save(any())).thenAnswer(call->{Shipment value=call.getArgument(0);GroupBuyOrder order=(GroupBuyOrder)org.springframework.test.util.ReflectionTestUtils.getField(value,"order");addresses.put(order.getId(),value);return value;});
        when(items.findByOrder_IdOrderByProduct_IdAsc(any())).thenAnswer(call->lines.get(call.getArgument(0)));
        when(shipments.findByOrder_Id(any())).thenAnswer(call->Optional.ofNullable(addresses.get(call.getArgument(0))));
        when(orders.lockById(any())).thenAnswer(call->Optional.ofNullable(stored.get(call.getArgument(0))));
        when(orders.findByParticipant_IdOrderByCreatedAtDesc(participantId)).thenAnswer(call->new java.util.ArrayList<>(stored.values()));
        UUID key=UUID.randomUUID();CreateRequest original=keyed(key,1);
        var first=service.create(groupId,original,authentication);
        assertEquals(first.id(),service.create(groupId,original,authentication).id());verify(product1,times(1)).reserve(1);
        verify(notifications,times(1)).notifyOnce(eq(leader),eq("order-created:" + first.id()),anyString(),anyString(),anyString());
        assertThrows(ResponseStatusException.class,()->service.create(groupId,keyed(UUID.randomUUID(),1),authentication));
        assertThrows(ResponseStatusException.class,()->service.create(groupId,keyed(key,2),authentication));
        service.cancel(first.id(),authentication);verify(product1,times(1)).release(1);
        var second=service.create(groupId,keyed(UUID.randomUUID(),1),authentication);
        assertNotEquals(first.id(),second.id());assertEquals(OrderStatus.PENDING,second.status());
        assertEquals(first.id(),service.create(groupId,original,authentication).id());
        assertEquals(OrderStatus.CANCELLED,stored.get(first.id()).getStatus());verify(product1,times(2)).reserve(1);
        assertEquals(2,service.findMine(authentication).size());assertEquals(second.id(),service.findMineForGroup(groupId,authentication).orElseThrow().id());
        service.cancel(second.id(),authentication);when(group.getStatus()).thenReturn(GroupBuyStatus.CLOSED);
        assertThrows(ResponseStatusException.class,()->service.create(groupId,keyed(UUID.randomUUID(),1),authentication));verify(product1,times(2)).reserve(1);
    }
    private CreateRequest keyed(UUID key,int quantity){return new CreateRequest(List.of(new ItemRequest(product1Id,quantity)),"TEST RECIPIENT","00000000000","00000","TEST ADDRESS",null,key);}
}
