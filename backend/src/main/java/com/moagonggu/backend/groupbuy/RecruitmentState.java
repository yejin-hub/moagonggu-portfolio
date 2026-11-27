package com.moagonggu.backend.groupbuy;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.Product;
import com.moagonggu.backend.domain.enums.GroupBuyProgressStatus;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.LogisticsStatus;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.ShipmentStatus;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyLogisticsRepository;
import com.moagonggu.backend.repository.OrderItemRepository;
import com.moagonggu.backend.repository.ProductRepository;
import com.moagonggu.backend.repository.ShipmentRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class RecruitmentState {
    public record Quantities(int available, int temporary, int confirmed) {}
    public record Snapshot(GroupBuyProgressStatus progress, Map<UUID, Quantities> products, int available) {
        public boolean successful() {
            return progress == GroupBuyProgressStatus.RECRUITMENT_SUCCESS
                || progress == GroupBuyProgressStatus.IN_PROGRESS || progress == GroupBuyProgressStatus.COMPLETED;
        }
    }

    private final ProductRepository products;
    private final GroupBuyOrderRepository orders;
    private final OrderItemRepository items;
    private final ShipmentRepository shipments;
    private final GroupBuyLogisticsRepository logistics;

    public RecruitmentState(ProductRepository products, GroupBuyOrderRepository orders,
        OrderItemRepository items, ShipmentRepository shipments) {
        this(products, orders, items, shipments, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public RecruitmentState(ProductRepository products, GroupBuyOrderRepository orders,
        OrderItemRepository items, ShipmentRepository shipments, GroupBuyLogisticsRepository logistics) {
        this.products = products;
        this.orders = orders;
        this.items = items;
        this.shipments = shipments;
        this.logistics = logistics;
    }

    public Snapshot inspect(GroupBuy group) {
        Instant now = Instant.now();
        List<Product> lines = products.findByGroupBuyIdOrderByCreatedAtAscIdAsc(group.getId());
        Map<UUID, Integer> temporary = new HashMap<>();
        Map<UUID, Integer> confirmed = new HashMap<>();
        boolean pendingInGrace = false;
        boolean allCompleted = true;
        boolean anyValidOrder = false;
        boolean progressed = false;
        for (GroupBuyOrder order : orders.findByGroupBuy_IdOrderByCreatedAtDesc(group.getId())) {
            if (order.getStatus() == OrderStatus.CANCELLED) continue;
            boolean pending = order.getStatus() == OrderStatus.PENDING;
            boolean livePending = pending && order.getPaymentDeadline() != null
                && now.isBefore(order.getPaymentDeadline());
            if (livePending) pendingInGrace = true;
            if (pending && !livePending) continue;
            anyValidOrder = true;
            if (order.getStatus() != OrderStatus.COMPLETED) allCompleted = false;
            else if (shipments.findByOrder_Id(order.getId()).map(shipment ->
                shipment.getStatus() == ShipmentStatus.DELIVERED && shipment.getDeliveredAt() != null).orElse(false) == false)
                allCompleted = false;
            if (order.getStatus() == OrderStatus.COMPLETED) progressed = true;
            for (var item : items.findByOrder_IdOrderByProduct_IdAsc(order.getId())) {
                Map<UUID, Integer> target = pending ? temporary : confirmed;
                target.merge(item.getProduct().getId(), item.getQuantity(), Integer::sum);
            }
        }
        Map<UUID, Quantities> quantities = new HashMap<>();
        boolean full = !lines.isEmpty();
        int available = 0;
        for (Product product : lines) {
            UUID id = product.getId();
            int paid = confirmed.getOrDefault(id, 0);
            int held = temporary.getOrDefault(id, 0);
            int free = product.getAvailableQuantity();
            quantities.put(id, new Quantities(free, held, paid));
            available += free;
            if (product.getStockQuantity() < 1 || paid < product.getStockQuantity()) full = false;
        }
        GroupBuyProgressStatus progress;
        if (group.getStatus() == GroupBuyStatus.CANCELLED) progress = GroupBuyProgressStatus.CANCELLED;
        else if (full) progress = anyValidOrder && allCompleted ? GroupBuyProgressStatus.COMPLETED
            : progressed || logistics != null && logistics.findByGroupBuyId(group.getId())
                .map(value -> value.getStatus() != LogisticsStatus.NOT_STARTED).orElse(false)
                ? GroupBuyProgressStatus.IN_PROGRESS : GroupBuyProgressStatus.RECRUITMENT_SUCCESS;
        else if (!now.isBefore(group.getRecruitmentEndsAt())) progress = pendingInGrace
            ? GroupBuyProgressStatus.RECRUITMENT_CLOSED : GroupBuyProgressStatus.FAILED;
        else if (now.isBefore(group.getRecruitmentStartsAt())) progress = GroupBuyProgressStatus.SCHEDULED;
        else progress = available == 0 ? GroupBuyProgressStatus.SOLD_OUT : GroupBuyProgressStatus.RECRUITING;
        return new Snapshot(progress, quantities, available);
    }
}
