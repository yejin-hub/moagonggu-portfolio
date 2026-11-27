package com.moagonggu.backend.order;

import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.OrderItem;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.enums.OrderStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class OrderDtos {
    private OrderDtos() {}

    public record ItemRequest(@NotNull UUID productId, @NotNull @Min(1) Integer quantity) {}
    public record LeaderCancelRequest(@NotBlank @Size(max=500) String reason) {}
    public record CreateRequest(
        @NotEmpty @Size(max=100) List<@NotNull @Valid ItemRequest> items,
        String recipientName,
        String recipientPhone,
        String postalCode,
        String addressLine1,
        String addressLine2, UUID requestKey
    ) {
        public CreateRequest(List<ItemRequest> items,String recipientName,String recipientPhone,String postalCode,String addressLine1,String addressLine2){
            this(items,recipientName,recipientPhone,postalCode,addressLine1,addressLine2,null);
        }
    }
    public record ItemResponse(UUID productId, String name, String imageUrl, int quantity, BigDecimal unitPrice,
        BigDecimal totalAmount) {
        static ItemResponse from(OrderItem item) {
            return new ItemResponse(item.getProduct().getId(), item.getSnapshotName(), item.getSnapshotImage(),
                item.getQuantity(), item.getUnitPrice(), item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())));
        }
    }
    public record AddressResponse(String recipientName, String recipientPhone, String postalCode,
        String addressLine1, String addressLine2) {
        static AddressResponse from(Shipment shipment) {
            if (shipment.getRecipientName() == null) return null;
            return new AddressResponse(shipment.getRecipientName(), shipment.getRecipientPhone(),
                shipment.getPostalCode(), shipment.getAddressLine1(), shipment.getAddressLine2());
        }
    }
    public record PaymentResponse(String bankName,String accountNumber,String accountHolder,Instant deadline) {}
    public record OrderResponse(UUID id, UUID groupBuyId, String groupBuyTitle, OrderStatus status,
        BigDecimal totalAmount, Instant createdAt, List<ItemResponse> items, AddressResponse shippingAddress, UUID leaderId, String coverImageUrl, PaymentResponse payment,
        String cancellationReason, Instant cancelledAt, String participantNickname, com.moagonggu.backend.domain.enums.ShipmentStatus shipmentStatus,
        com.moagonggu.backend.domain.enums.GroupBuyProgressStatus groupProgressStatus) {
        public OrderResponse(UUID id,UUID groupBuyId,String groupBuyTitle,OrderStatus status,BigDecimal totalAmount,Instant createdAt,List<ItemResponse> items,AddressResponse shippingAddress,UUID leaderId,String coverImageUrl,PaymentResponse payment,String cancellationReason,Instant cancelledAt,String participantNickname){
            this(id,groupBuyId,groupBuyTitle,status,totalAmount,createdAt,items,shippingAddress,leaderId,coverImageUrl,payment,cancellationReason,cancelledAt,participantNickname,null,null);
        }
        public OrderResponse(UUID id,UUID groupBuyId,String groupBuyTitle,OrderStatus status,BigDecimal totalAmount,Instant createdAt,List<ItemResponse> items,AddressResponse shippingAddress,UUID leaderId,String coverImageUrl,PaymentResponse payment,String cancellationReason,Instant cancelledAt) {
            this(id,groupBuyId,groupBuyTitle,status,totalAmount,createdAt,items,shippingAddress,leaderId,coverImageUrl,payment,cancellationReason,cancelledAt,null,null,null);
        }
        public OrderResponse(UUID id, UUID groupBuyId, String groupBuyTitle, OrderStatus status, BigDecimal totalAmount, Instant createdAt, List<ItemResponse> items, AddressResponse shippingAddress) {
            this(id,groupBuyId,groupBuyTitle,status,totalAmount,createdAt,items,shippingAddress,null,null,null,null,null,null,null,null);
        }
        static OrderResponse from(GroupBuyOrder order, List<OrderItem> items, Shipment shipment) {
            return from(order, items, shipment, null);
        }
        static OrderResponse from(GroupBuyOrder order, List<OrderItem> items, Shipment shipment,
            com.moagonggu.backend.domain.enums.GroupBuyProgressStatus groupProgressStatus) {
            return new OrderResponse(order.getId(), order.getGroupBuy().getId(), order.getGroupBuy().getTitle(),
                order.getStatus(), order.getTotalAmount(), order.getCreatedAt(),
                items.stream().map(ItemResponse::from).toList(), shipment == null ? null : AddressResponse.from(shipment), order.getGroupBuy().getLeader().getId(), order.getGroupBuy().getCoverImageUrl(),
                order.getPaymentDeadline()==null ? null : new PaymentResponse(order.getBankName(),order.getBankAccount(),order.getBankHolder(),order.getPaymentDeadline()),
                order.getCancellationReason(), order.getCancelledAt(), order.getParticipant().getDisplayName(),
                shipment == null ? null : shipment.getPreparingAt() == null ? null : shipment.getStatus(), groupProgressStatus);
        }
    }
}
