package com.moagonggu.backend.order;

import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.OrderItem;
import com.moagonggu.backend.domain.RefundRequest;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.ShipmentStatus;
import com.moagonggu.backend.domain.enums.CarrierCode;
import com.moagonggu.backend.domain.enums.DeliveryMethod;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.GroupBuyLogisticsRepository;
import com.moagonggu.backend.repository.OrderItemRepository;
import com.moagonggu.backend.repository.RefundRequestRepository;
import com.moagonggu.backend.repository.ShipmentRepository;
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
public class ShipmentService {
    public record ShipmentItem(UUID productId, String name, int quantity) {}

    public record ShipmentView(
        UUID orderId,
        UUID groupBuyId,
        String groupBuyTitle,
        OrderStatus orderStatus,
        String participantNickname,
        ShipmentStatus status,
        String carrier,
        String trackingNumber,
        Instant preparingAt,
        Instant shippedAt,
        Instant deliveredAt,
        Instant receiptConfirmedAt,
        Instant updatedAt,
        List<ShipmentItem> items,
        boolean canPrepare,
        boolean canShip,
        boolean canEditTracking,
        boolean canDeliver,
        boolean canCompleteTransaction,
        String blockedReason,
        DeliveryMethod deliveryMethod,
        String recipientName,
        String recipientPhone,
        String postalCode,
        String addressLine1,
        String addressLine2,
        String storeName,
        String storeAddress,
        boolean secondPaymentEligible
    ) {}

    private static final List<RefundRequest.Status> BLOCKING_REFUND_STATUSES =
        List.of(RefundRequest.Status.REQUESTED, RefundRequest.Status.REVIEWING, RefundRequest.Status.COMPLETED);

    private final GroupBuyOrderRepository orders;
    private final GroupBuyRepository groups;
    private final OrderItemRepository items;
    private final ShipmentRepository shipments;
    private final RefundRequestRepository refunds;
    private final CurrentUserResolver users;
    private final GroupBuyLogisticsRepository logistics;
    private final SecondPaymentService secondPayments;
    private final MemberNotificationService notifications;

    public ShipmentService(
        GroupBuyOrderRepository orders,
        GroupBuyRepository groups,
        OrderItemRepository items,
        ShipmentRepository shipments,
        RefundRequestRepository refunds,
        CurrentUserResolver users,
        GroupBuyLogisticsRepository logistics,
        SecondPaymentService secondPayments,
        MemberNotificationService notifications
    ) {
        this.orders = orders;
        this.groups = groups;
        this.items = items;
        this.shipments = shipments;
        this.refunds = refunds;
        this.users = users;
        this.logistics = logistics;
        this.secondPayments = secondPayments;
        this.notifications = notifications;
    }

    public List<ShipmentView> listForGroup(UUID groupId, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        var group = groups.findByIdAndDeletedAtIsNull(groupId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구를 찾을 수 없습니다."));
        requireLeader(group.getLeader().getId(), leader);
        return orders.findByGroupBuy_IdOrderByCreatedAtDesc(groupId).stream()
            .map(order -> view(order, shipments.findByOrder_Id(order.getId()).orElse(null)))
            .toList();
    }

    public ShipmentView findMine(UUID orderId, Authentication authentication) {
        User participant = users.requireConfigured(authentication);
        GroupBuyOrder order = orders.findById(orderId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        if (!order.getParticipant().getId().equals(participant.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다.");
        }
        return view(order, shipments.findByOrder_Id(orderId).orElse(null));
    }

    @Transactional
    public ShipmentView confirmReceipt(UUID orderId, Authentication authentication) {
        User participant = users.requireConfigured(authentication);
        GroupBuyOrder order = orders.lockById(orderId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        if (!order.getParticipant().getId().equals(participant.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다.");
        }
        Shipment shipment = shipments.findByOrder_Id(orderId)
            .orElseThrow(() -> conflict("배송 완료된 주문만 수령 확인할 수 있습니다."));
        if (order.getStatus() != OrderStatus.COMPLETED
            || shipment.getStatus() != ShipmentStatus.DELIVERED || shipment.getDeliveredAt() == null) {
            throw conflict("배송 완료된 주문만 수령 확인할 수 있습니다.");
        }
        if (shipment.getReceiptConfirmedAt() == null) {
            if (refunds.existsByOrder_IdAndStatusIn(orderId, BLOCKING_REFUND_STATUSES)) {
                throw conflict("환불 요청·검토 또는 환불 완료된 주문은 수령 확인할 수 없습니다.");
            }
            shipment.confirmReceipt(Instant.now());
        }
        notifyReviewAvailable(order);
        return view(order, shipment);
    }

    @Transactional
    public ShipmentView startPreparing(UUID orderId, Authentication authentication) {
        GroupBuyOrder order = lockedOrder(orderId, authentication);
        Shipment shipment = requiredShipment(orderId);
        requireNewDeliveryEligible(order, shipment);
        if (shipment.getStatus() != ShipmentStatus.PREPARING || shipment.getPreparingAt() != null) {
            throw conflict("배송 준비 등록은 한 번만 할 수 있습니다.");
        }
        shipment.startPreparing(Instant.now());
        return view(order, shipment);
    }

    @Transactional
    public ShipmentView ship(UUID orderId, String carrier, String trackingNumber, Authentication authentication) {
        GroupBuyOrder order = lockedOrder(orderId, authentication);
        Shipment shipment = requiredShipment(orderId);
        requireOrderAndRefundEligible(order);
        String cleanCarrier = cleanRequired(carrier, 80, "택배사를 선택해 주세요.");
        String cleanTracking = cleanRequired(trackingNumber, 100, "송장번호를 입력해 주세요.");
        if (containsControlCharacters(cleanCarrier) || containsControlCharacters(cleanTracking)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "택배사와 송장번호에 사용할 수 없는 문자가 있습니다.");
        }
        CarrierCode carrierCode = parseCarrier(cleanCarrier);
        DeliveryMethod method = shipment.getDeliveryMethod() == null ? DeliveryMethod.HOME : shipment.getDeliveryMethod();
        if (!carrierCode.supports(method)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "배송 방법과 택배사가 일치하지 않습니다.");
        }
        if (!cleanTracking.matches("[A-Za-z0-9-]{3,100}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "운송장번호는 영문, 숫자, 하이픈으로 입력해 주세요.");
        }
        if (shipment.getPreparingAt() == null) {
            throw conflict("배송 준비 등록 후에만 발송 처리할 수 있습니다.");
        }
        if (shipment.getStatus() == ShipmentStatus.PREPARING) {
            requireNewDeliveryEligible(order, shipment);
            boolean firstDispatch = shipment.getShippedAt() == null;
            shipment.ship(cleanCarrier, cleanTracking, Instant.now());
            if (firstDispatch) {
                notifications.notifyOnce(order.getParticipant(), "shipment-shipped:" + orderId,
                    "주문 상품 발송", cleanCarrier + " · 송장번호 " + cleanTracking,
                    "/mypage/orders/" + orderId);
            }
        } else if (shipment.getStatus() == ShipmentStatus.SHIPPED
            || shipment.getStatus() == ShipmentStatus.IN_TRANSIT) {
            shipment.correctTracking(cleanCarrier, cleanTracking);
        } else {
            throw conflict("배송 준비 또는 배송 중 상태에서만 송장 정보를 저장할 수 있습니다.");
        }
        return view(order, shipment);
    }

    @Transactional
    public ShipmentView deliver(UUID orderId, Authentication authentication) {
        GroupBuyOrder order = lockedOrder(orderId, authentication);
        Shipment shipment = requiredShipment(orderId);
        requireOrderAndRefundEligible(order);
        if (!secondPayments.deliveryEligible(orderId)) {
            throw conflict("2차금 입금 확인 또는 명시적인 0원 확정 후 거래를 완료할 수 있습니다.");
        }
        if (shipment.getStatus() == ShipmentStatus.DELIVERED) {
            if (shipment.getDeliveredAt() == null) {
                throw conflict("배송 완료 시각을 확인할 수 없어 거래 완료로 반영할 수 없습니다.");
            }
            order.completeTransaction();
            notifyDeliveryCompleted(order);
            return view(order, shipment);
        }
        if (shipment.getStatus() != ShipmentStatus.SHIPPED
            && shipment.getStatus() != ShipmentStatus.IN_TRANSIT) {
            throw conflict("배송 중 상태에서만 배송 완료 처리할 수 있습니다.");
        }
        if (isBlank(shipment.getCarrier()) || isBlank(shipment.getTrackingNumber())) {
            throw conflict("배송 완료 전에 유효한 택배사와 송장번호가 필요합니다.");
        }
        shipment.deliver(Instant.now());
        order.completeTransaction();
        notifyDeliveryCompleted(order);
        return view(order, shipment);
    }

    private void notifyDeliveryCompleted(GroupBuyOrder order) {
        UUID orderId = order.getId();
        notifications.notifyOnce(order.getParticipant(), "review-delivery-complete:" + orderId + ":participant",
            "배송이 완료됐어요", "수령 확인 전에는 리뷰를 작성할 수 없습니다. 수령 확인 시각부터 14일 안에 공구장 리뷰를 작성할 수 있어요.",
            "/mypage/orders/" + orderId);
        notifications.notifyOnce(order.getGroupBuy().getLeader(), "review-delivery-complete:" + orderId + ":leader",
            "배송이 완료됐어요", "참여자가 수령 확인하기 전에는 리뷰를 작성할 수 없습니다. 참여자의 수령 확인 시각부터 14일 안에 참여자 리뷰를 작성할 수 있어요.",
            "/mypage/hosted/" + order.getGroupBuy().getId() + "/orders/" + orderId);
    }

    private void notifyReviewAvailable(GroupBuyOrder order) {
        UUID orderId = order.getId();
        notifications.notifyOnce(order.getParticipant(), "review-available:" + orderId + ":participant",
            "수령 확인이 완료되어 리뷰를 작성할 수 있어요", "수령 확인 시각부터 14일 안에 공구장 리뷰를 남겨 주세요.",
            "/mypage/orders/" + orderId);
        notifications.notifyOnce(order.getGroupBuy().getLeader(), "review-available:" + orderId + ":leader",
            "수령 확인이 완료되어 리뷰를 작성할 수 있어요", "참여자의 수령 확인 시각부터 14일 안에 참여자 리뷰를 남겨 주세요.",
            "/mypage/hosted/" + order.getGroupBuy().getId() + "/orders/" + orderId);
    }

    private GroupBuyOrder lockedOrder(UUID orderId, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        GroupBuyOrder order = orders.lockById(orderId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        requireLeader(order.getGroupBuy().getLeader().getId(), leader);
        return order;
    }

    private void requireLeader(UUID leaderId, User user) {
        if (!leaderId.equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "해당 공구의 공구장만 배송 정보를 관리할 수 있습니다.");
        }
    }

    private Shipment requiredShipment(UUID orderId) {
        return shipments.findByOrder_Id(orderId)
            .orElseThrow(() -> conflict("주문 배송지 정보가 없어 배송을 등록할 수 없습니다."));
    }

    private void requireOrderAndRefundEligible(GroupBuyOrder order) {
        if (order.getStatus() != OrderStatus.CONFIRMED) {
            throw conflict(order.getStatus() == OrderStatus.PENDING
                ? "입금 확인된 주문만 배송 처리할 수 있습니다."
                : "취소되었거나 배송 처리할 수 없는 주문입니다.");
        }
        if (refunds.existsByOrder_IdAndStatusIn(order.getId(), BLOCKING_REFUND_STATUSES)) {
            throw conflict("환불 요청·검토가 진행 중이거나 환불 완료된 주문은 배송 처리할 수 없습니다.");
        }
    }

    private void requireNewDeliveryEligible(GroupBuyOrder order, Shipment shipment) {
        requireOrderAndRefundEligible(order);
        var groupLogistics = logistics.findByGroupBuyId(order.getGroupBuy().getId()).orElse(null);
        if (groupLogistics == null || groupLogistics.getStatus() != com.moagonggu.backend.domain.enums.LogisticsStatus.ARRIVED) {
            throw conflict("공구의 국내 입고 완료 후 배송 처리할 수 있습니다.");
        }
        if (!shipment.hasValidRecipient()) {
            throw conflict("배송 방법과 유효한 수령 정보를 먼저 제출해야 합니다.");
        }
        if (!secondPayments.deliveryEligible(order.getId())) {
            throw conflict("2차금 입금 확인 또는 명시적인 0원 확정 후 배송할 수 있습니다.");
        }
    }

    private ShipmentView view(GroupBuyOrder order, Shipment shipment) {
        boolean hasStarted = shipment != null && shipment.getPreparingAt() != null;
        ShipmentStatus status = hasStarted ? shipment.getStatus() : null;
        if (status == ShipmentStatus.IN_TRANSIT) {
            status = ShipmentStatus.SHIPPED;
        }
        boolean blockingRefund = refunds.existsByOrder_IdAndStatusIn(order.getId(), BLOCKING_REFUND_STATUSES);
        boolean paymentEligible = secondPayments.deliveryEligible(order.getId());
        boolean baseEligible = order.getStatus() == OrderStatus.CONFIRMED && !blockingRefund;
        boolean prerequisites = baseEligible && shipment != null && newDeliveryBlock(order, shipment, paymentEligible) == null;
        boolean canPrepare = prerequisites && !hasStarted && shipment.getStatus() == ShipmentStatus.PREPARING;
        boolean canShip = prerequisites && hasStarted && shipment.getStatus() == ShipmentStatus.PREPARING;
        boolean canEditTracking = baseEligible && hasStarted
            && (shipment.getStatus() == ShipmentStatus.SHIPPED || shipment.getStatus() == ShipmentStatus.IN_TRANSIT);
        boolean canDeliver = canEditTracking;
        boolean canCompleteTransaction = baseEligible && paymentEligible && shipment != null
            && shipment.getStatus() == ShipmentStatus.DELIVERED && shipment.getDeliveredAt() != null;
        String blockedReason = blockedReason(order, shipment, baseEligible, paymentEligible, canCompleteTransaction);
        List<ShipmentItem> orderItems = items.findByOrder_IdOrderByProduct_IdAsc(order.getId()).stream()
            .map(this::item).toList();
        return new ShipmentView(
            order.getId(),
            order.getGroupBuy().getId(),
            order.getGroupBuy().getTitle(),
            order.getStatus(),
            order.getParticipant().getDisplayName(),
            status,
            shipment == null ? null : shipment.getCarrier(),
            shipment == null ? null : shipment.getTrackingNumber(),
            shipment == null ? null : shipment.getPreparingAt(),
            shipment == null ? null : shipment.getShippedAt(),
            shipment == null ? null : shipment.getDeliveredAt(),
            shipment == null ? null : shipment.getReceiptConfirmedAt(),
            shipment == null ? null : shipment.getUpdatedAt(),
            orderItems,
            canPrepare,
            canShip,
            canEditTracking,
            canDeliver,
            canCompleteTransaction,
            blockedReason,
            shipment == null ? null : shipment.getDeliveryMethod(),
            shipment == null ? null : shipment.getRecipientName(),
            shipment == null ? null : shipment.getRecipientPhone(),
            shipment == null ? null : shipment.getPostalCode(),
            shipment == null ? null : shipment.getAddressLine1(),
            shipment == null ? null : shipment.getAddressLine2(),
            shipment == null ? null : shipment.getStoreName(),
            shipment == null ? null : shipment.getStoreAddress(),
            paymentEligible
        );
    }

    private ShipmentItem item(OrderItem item) {
        return new ShipmentItem(item.getProduct().getId(), item.getSnapshotName(), item.getQuantity());
    }

    private String blockedReason(GroupBuyOrder order, Shipment shipment, boolean eligible,
            boolean paymentEligible, boolean canCompleteTransaction) {
        if (order.getStatus() == OrderStatus.COMPLETED) return "배송과 거래가 완료되었습니다.";
        if (order.getStatus() == OrderStatus.PENDING) return "입금 확인 전에는 배송할 수 없습니다.";
        if (order.getStatus() != OrderStatus.CONFIRMED) return "취소되었거나 배송할 수 없는 주문입니다.";
        if (!eligible) return "환불 요청·검토가 진행 중이거나 환불 완료된 주문입니다.";
        if (shipment == null) return "저장된 배송지 정보가 없어 배송을 등록할 수 없습니다.";
        if (shipment.getStatus() == ShipmentStatus.DELIVERED) return canCompleteTransaction
            ? "배송 완료 상태를 주문 거래 완료로 반영해 주세요."
            : paymentEligible ? "배송 완료 시각을 확인할 수 없습니다." : "2차금 확인 후 거래 완료로 반영할 수 있습니다.";
        if (shipment.getStatus() == ShipmentStatus.RETURNED) return "반송 상태의 배송 변경은 지원하지 않습니다.";
        if (shipment.getStatus() == ShipmentStatus.CANCELLED) return "취소된 배송은 변경할 수 없습니다.";
        return newDeliveryBlock(order, shipment, paymentEligible);
    }

    private String newDeliveryBlock(GroupBuyOrder order, Shipment shipment, boolean paymentEligible) {
        var groupLogistics = logistics.findByGroupBuyId(order.getGroupBuy().getId()).orElse(null);
        if (groupLogistics == null || groupLogistics.getStatus() != com.moagonggu.backend.domain.enums.LogisticsStatus.ARRIVED) {
            return "공구의 국내 입고 전에는 배송할 수 없습니다.";
        }
        if (!shipment.hasValidRecipient()) return "참여자가 배송 방법과 수령 정보를 제출해야 합니다.";
        if (!paymentEligible) return "2차금 입금 확인 또는 0원 확정이 필요합니다.";
        return null;
    }

    private static String cleanRequired(String value, int maxLength, String message) {
        if (value == null || value.isBlank() || value.strip().length() > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        return value.strip();
    }

    private static boolean containsControlCharacters(String value) {
        return value.codePoints().anyMatch(Character::isISOControl);
    }

    private static CarrierCode parseCarrier(String value) {
        return switch (value) {
            case "CJ대한통운" -> CarrierCode.CJ_LOGISTICS;
            case "한진택배" -> CarrierCode.HANJIN;
            case "롯데택배" -> CarrierCode.LOTTE;
            case "우체국택배" -> CarrierCode.KOREA_POST;
            case "로젠택배" -> CarrierCode.LOGEN;
            case "기타" -> CarrierCode.OTHER;
            case "CU POST" -> CarrierCode.CU_POST;
            case "GS Postbox" -> CarrierCode.GS_POSTBOX;
            default -> {
                try { yield CarrierCode.valueOf(value); }
                catch (IllegalArgumentException failure) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "지원하지 않는 택배사입니다.");
                }
            }
        };
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
