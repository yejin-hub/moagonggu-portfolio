package com.moagonggu.backend.groupbuy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.OrderItem;
import com.moagonggu.backend.domain.Product;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.GroupBuyProgressStatus;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.ShipmentStatus;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.OrderItemRepository;
import com.moagonggu.backend.repository.ProductRepository;
import com.moagonggu.backend.repository.ShipmentRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class RecruitmentStateTests {
    private final ProductRepository products = mock(ProductRepository.class);
    private final GroupBuyOrderRepository orders = mock(GroupBuyOrderRepository.class);
    private final OrderItemRepository items = mock(OrderItemRepository.class);
    private final ShipmentRepository shipments = mock(ShipmentRepository.class);
    private final RecruitmentState state = new RecruitmentState(products, orders, items, shipments);

    private GroupBuy group(boolean ended) {
        Instant now = Instant.now();
        GroupBuy group = new GroupBuy("Split", "", mock(User.class), GroupBuyStatus.RECRUITING,
            now.minusSeconds(7200), ended ? now.minusSeconds(3600) : now.plusSeconds(3600), GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group, "id", UUID.randomUUID());
        return group;
    }

    private Product product(GroupBuy group) {
        Product product = new Product(group, "Member", "", BigDecimal.ONE, 1, null);
        ReflectionTestUtils.setField(product, "id", UUID.randomUUID());
        when(products.findByGroupBuyIdOrderByCreatedAtAscIdAsc(group.getId())).thenReturn(List.of(product));
        return product;
    }

    private GroupBuyOrder order(GroupBuy group, Product product, OrderStatus status, Instant created) {
        GroupBuyOrder order = new GroupBuyOrder(group, mock(User.class), OrderStatus.PENDING, BigDecimal.ONE);
        ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
        order.snapshotPayment(created);
        if (status == OrderStatus.CONFIRMED || status == OrderStatus.COMPLETED) order.confirmPayment();
        if (status == OrderStatus.COMPLETED) order.completeTransaction();
        product.reserve(1);
        when(orders.findByGroupBuy_IdOrderByCreatedAtDesc(group.getId())).thenReturn(List.of(order));
        when(items.findByOrder_IdOrderByProduct_IdAsc(order.getId()))
            .thenReturn(List.of(new OrderItem(order, product, 1, BigDecimal.ONE)));
        return order;
    }

    @Test void temporaryHoldDoesNotCompleteRecruitment() {
        GroupBuy group = group(false); Product product = product(group);
        order(group, product, OrderStatus.PENDING, Instant.now());
        var snapshot = state.inspect(group);
        assertEquals(GroupBuyProgressStatus.SOLD_OUT, snapshot.progress());
        assertEquals(1, snapshot.products().get(product.getId()).temporary());
        assertEquals(0, snapshot.products().get(product.getId()).confirmed());
    }

    @Test void confirmedQuantitySucceedsBeforeDeadline() {
        GroupBuy group = group(false); Product product = product(group);
        order(group, product, OrderStatus.CONFIRMED, Instant.now());
        assertEquals(GroupBuyProgressStatus.RECRUITMENT_SUCCESS, state.inspect(group).progress());
    }

    @Test void completedOrderRequiresActualDelivery() {
        GroupBuy group = group(false); Product product = product(group);
        GroupBuyOrder order = order(group, product, OrderStatus.COMPLETED, Instant.now());
        Shipment shipment = mock(Shipment.class);
        when(shipments.findByOrder_Id(order.getId())).thenReturn(Optional.of(shipment));
        when(shipment.getStatus()).thenReturn(ShipmentStatus.DELIVERED);
        assertEquals(GroupBuyProgressStatus.IN_PROGRESS, state.inspect(group).progress());
        when(shipment.getDeliveredAt()).thenReturn(Instant.now());
        assertEquals(GroupBuyProgressStatus.COMPLETED, state.inspect(group).progress());
    }

    @Test void deadlineWaitsForPriorPendingPaymentWindow() {
        GroupBuy group = group(true); Product product = product(group);
        order(group, product, OrderStatus.PENDING, Instant.now().minusSeconds(4000));
        assertEquals(GroupBuyProgressStatus.RECRUITMENT_CLOSED, state.inspect(group).progress());
    }

    @Test void expiredPendingIsNotSuccessAndEndsInFailure() {
        GroupBuy group = group(true); Product product = product(group);
        order(group, product, OrderStatus.PENDING, Instant.now().minusSeconds(90000));
        assertEquals(GroupBuyProgressStatus.FAILED, state.inspect(group).progress());
    }

    @Test void everyProductMustBeConfirmedEvenWhenSomeOrdersAreCompleted() {
        GroupBuy group = group(false); Product first = product(group);
        Product second = new Product(group, "Other member", "", BigDecimal.ONE, 1, null);
        ReflectionTestUtils.setField(second, "id", UUID.randomUUID());
        when(products.findByGroupBuyIdOrderByCreatedAtAscIdAsc(group.getId())).thenReturn(List.of(first, second));
        GroupBuyOrder completed = order(group, first, OrderStatus.COMPLETED, Instant.now());
        Shipment shipment = mock(Shipment.class);
        when(shipments.findByOrder_Id(completed.getId())).thenReturn(Optional.of(shipment));
        when(shipment.getStatus()).thenReturn(ShipmentStatus.DELIVERED);
        when(shipment.getDeliveredAt()).thenReturn(Instant.now());
        assertEquals(GroupBuyProgressStatus.RECRUITING, state.inspect(group).progress());
        GroupBuyOrder paid = new GroupBuyOrder(group, mock(User.class), OrderStatus.CONFIRMED, BigDecimal.ONE);
        ReflectionTestUtils.setField(paid, "id", UUID.randomUUID());
        second.reserve(1);
        when(orders.findByGroupBuy_IdOrderByCreatedAtDesc(group.getId())).thenReturn(List.of(completed, paid));
        when(items.findByOrder_IdOrderByProduct_IdAsc(paid.getId()))
            .thenReturn(List.of(new OrderItem(paid, second, 1, BigDecimal.ONE)));
        assertEquals(GroupBuyProgressStatus.IN_PROGRESS, state.inspect(group).progress());
    }
}
