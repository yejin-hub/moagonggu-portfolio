package com.moagonggu.backend.order;

import static com.moagonggu.backend.order.OrderDtos.*;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.OrderItem;
import com.moagonggu.backend.domain.Product;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.ShipmentStatus;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.OrderItemRepository;
import com.moagonggu.backend.repository.ProductRepository;
import com.moagonggu.backend.repository.ShipmentRepository;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.groupbuy.RecruitmentState;
import com.moagonggu.backend.notification.MemberNotificationService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class OrderService {
    private static final BigDecimal MAX_ORDER_TOTAL = new BigDecimal("9999999999.99");
    private final GroupBuyRepository groups;
    private final GroupBuyOrderRepository orders;
    private final ProductRepository products;
    private final OrderItemRepository items;
    private final ShipmentRepository shipments;
    private final CurrentUserResolver users;
    private final RecruitmentState recruitment;
    private final MemberNotificationService notifications;

    public OrderService(GroupBuyRepository groups, GroupBuyOrderRepository orders, ProductRepository products,
        OrderItemRepository items, ShipmentRepository shipments, CurrentUserResolver users,
        MemberNotificationService notifications) {
        this(groups, orders, products, items, shipments, users,
            new RecruitmentState(products, orders, items, shipments), notifications);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public OrderService(GroupBuyRepository groups, GroupBuyOrderRepository orders, ProductRepository products,
        OrderItemRepository items, ShipmentRepository shipments, CurrentUserResolver users, RecruitmentState recruitment,
        MemberNotificationService notifications) {
        this.groups = groups;
        this.orders = orders;
        this.products = products;
        this.items = items;
        this.shipments = shipments;
        this.users = users;
        this.recruitment = recruitment;
        this.notifications = notifications;
    }

    @Transactional
    public OrderResponse create(UUID groupBuyId, CreateRequest request, Authentication authentication) {
        User participant = users.requireConfigured(authentication);
        GroupBuy group = groups.lockActiveById(groupBuyId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구를 찾을 수 없습니다."));
        if (group.getLeader().getId().equals(participant.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "공구장은 자신의 공구에 주문할 수 없습니다.");
        }
        validateRequest(request);

        String fingerprint=fingerprint(groupBuyId,request);
        if(request.requestKey()!=null){
            var retry=orders.findByParticipant_IdAndRequestKey(participant.getId(),request.requestKey());
            if(retry.isPresent()){
                if(!groupBuyId.equals(retry.get().getGroupBuy().getId()) || !fingerprint.equals(retry.get().getRequestFingerprint()))
                    throw new ResponseStatusException(HttpStatus.CONFLICT,"같은 요청 번호로 다른 주문을 접수할 수 없습니다.");
                return OrderResponse.from(retry.get(), items.findByOrder_IdOrderByProduct_IdAsc(retry.get().getId()),
                    shipments.findByOrder_Id(retry.get().getId()).orElse(null));
            }
        }
        var previous = orders.findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(groupBuyId, participant.getId(),OrderStatus.CANCELLED);
        if (previous.isPresent()) {
            GroupBuyOrder existing = previous.get();
            List<OrderItem> existingItems = items.findByOrder_IdOrderByProduct_IdAsc(existing.getId());
            Shipment address = shipments.findByOrder_Id(existing.getId()).orElse(null);
            if (request.requestKey()==null && sameRequest(request, existingItems) && existing.getStatus() != OrderStatus.CANCELLED) {
                return OrderResponse.from(existing, existingItems, address);
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이 공구의 주문이 이미 접수되었습니다.");
        }
        if(request.requestKey()==null && orders.findFirstByGroupBuy_IdAndParticipant_IdOrderByCreatedAtDescIdDesc(groupBuyId,participant.getId()).isPresent())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"재주문은 새로운 요청 번호가 필요합니다. 공구 상세에서 다시 주문해 주세요.");

        Instant now = Instant.now();
        for (UUID expiredId : orders.findExpiredIdsForGroup(groupBuyId, now)) expire(expiredId);
        if (group.getBankAccount()==null) throw new ResponseStatusException(HttpStatus.CONFLICT,"Bank account is required");
        if (group.getStatus() != GroupBuyStatus.RECRUITING || now.isBefore(group.getRecruitmentStartsAt())
            || !now.isBefore(group.getRecruitmentEndsAt()) || recruitment.inspect(group).successful()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "모집 기간이 아니거나 이미 마감된 공구입니다.");
        }

        if (group.getBankAccount()==null) throw new ResponseStatusException(HttpStatus.CONFLICT,"공구 계좌 설정과 주문 상태·입금 기한을 확인해 주세요.");
        List<UUID> orderedIds = request.items().stream().map(ItemRequest::productId).sorted().toList();
        if (new HashSet<>(orderedIds).size() != orderedIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "같은 상품은 한 번만 선택해 주세요.");
        }
        List<Product> lockedProducts = products.lockAllByIdInOrderById(orderedIds);
        if (lockedProducts.size() != orderedIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "상품 정보를 확인할 수 없습니다.");
        }
        Map<UUID, Product> byId = new HashMap<>();
        lockedProducts.forEach(product -> byId.put(product.getId(), product));

        BigDecimal total = BigDecimal.ZERO;
        List<ReservedLine> reservedLines = new ArrayList<>(request.items().size());
        for (ItemRequest item : request.items()) {
            Product product = byId.get(item.productId());
            if (product == null || product.getGroupBuy() == null
                || !groupBuyId.equals(product.getGroupBuy().getId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "공구에 속한 상품만 주문할 수 있습니다.");
            }
            int available = product.getAvailableQuantity();
            if (item.quantity() > available) {
                throw new StockUnavailableException(product.getId(), available);
            }
            product.reserve(item.quantity());
            total = total.add(product.getUnitPrice().multiply(BigDecimal.valueOf(item.quantity())));
            if (total.compareTo(MAX_ORDER_TOTAL) > 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "주문 금액이 허용 한도를 초과했습니다.");
            }
            reservedLines.add(new ReservedLine(product, item.quantity(), product.getUnitPrice()));
        }

        GroupBuyOrder order = orders.save(new GroupBuyOrder(group, participant, OrderStatus.PENDING, total));
        order.identifyRequest(request.requestKey(),fingerprint);
        order.snapshotPayment(now);
        List<OrderItem> savedItems = items.saveAll(reservedLines.stream()
            .map(item -> new OrderItem(order, item.product(), item.quantity(), item.unitPrice()))
            .toList());
        Shipment shipment = shipments.save(new Shipment(order, ShipmentStatus.PREPARING));
        OrderResponse response = OrderResponse.from(order, savedItems, shipment, recruitment.inspect(group).progress());
        notifications.notifyOnce(order.getGroupBuy().getLeader(), "order-created:" + order.getId(),
            "새로운 주문서가 등록됐어요", "공구명: " + order.getGroupBuy().getTitle() + " · 새 주문서를 확인해 주세요.",
            "/mypage/hosted/" + order.getGroupBuy().getId() + "/orders/" + order.getId());
        return response;
    }

    public List<OrderResponse> findMine(Authentication authentication) {
        User participant = users.requireConfigured(authentication);
        return orders.findByParticipant_IdOrderByCreatedAtDesc(participant.getId()).stream()
            .map(this::toResponse)
            .toList();
    }

    public OrderResponse findMine(UUID orderId, Authentication authentication) {
        User participant = users.requireConfigured(authentication);
        GroupBuyOrder order = orders.findByIdAndParticipant_Id(orderId, participant.getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        return toResponse(order);
    }

    public java.util.Optional<OrderResponse> findMineForGroup(UUID groupId, Authentication authentication) {
        User participant=users.requireConfigured(authentication);
        var active=orders.findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(groupId,participant.getId(),OrderStatus.CANCELLED);
        return active.or(()->orders.findFirstByGroupBuy_IdAndParticipant_IdOrderByCreatedAtDescIdDesc(groupId,participant.getId())).map(this::toResponse);
    }
    public OrderResponse leaderOrder(UUID groupId, UUID orderId, Authentication authentication) {
        User leader=users.requireConfigured(authentication);
        GroupBuyOrder order=orders.findById(orderId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!order.getGroupBuy().getId().equals(groupId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        requireLeader(order.getGroupBuy(),leader);
        return toResponse(order);
    }

    public record OrderPolicy(boolean acceptingOrders, int paymentHours,boolean canReorder) {}
    public OrderPolicy policy(UUID id, Authentication auth) {
        User user=users.requireConfigured(auth);
        GroupBuy group=groups.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Instant now=Instant.now();
        boolean open=group.getStatus()==GroupBuyStatus.RECRUITING && !now.isBefore(group.getRecruitmentStartsAt()) && now.isBefore(group.getRecruitmentEndsAt())
            && !recruitment.inspect(group).successful()
            && group.getBankAccount()!=null && !group.getLeader().getId().equals(user.getId())
            && orders.findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(id,user.getId(),OrderStatus.CANCELLED).isEmpty()
            && products.findByGroupBuyIdOrderByCreatedAtAscIdAsc(id).stream().anyMatch(p->p.getAvailableQuantity()>0);
        boolean cancelled=orders.findFirstByGroupBuy_IdAndParticipant_IdOrderByCreatedAtDescIdDesc(id,user.getId()).map(o->o.getStatus()==OrderStatus.CANCELLED).orElse(false);
        return new OrderPolicy(open,24,open&&cancelled);
    }
    public record BankRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=80) String bankName,
        @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Pattern(regexp="[0-9 -]{6,64}") String accountNumber,
        @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=80) String accountHolder,
        @jakarta.validation.constraints.Min(24) @jakarta.validation.constraints.Max(24) int paymentHours) {}
    private void requireLeader(GroupBuy group,User user) {
        if (!group.getLeader().getId().equals(user.getId())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    @Transactional
    public BankRequest configureBank(UUID id,BankRequest request,Authentication auth) {
        User user=users.requireConfigured(auth);
        GroupBuy group=groups.lockActiveById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireLeader(group,user);
        if (request.accountNumber().replaceAll("[^0-9]", "").length() < 6)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "계좌번호를 확인해 주세요.");
        if (request.paymentHours() != 24) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "First payment deadline is 24 hours");
        group.configureBank(request.bankName().strip(),request.accountNumber().strip(),request.accountHolder().strip(),24);
        return request;
    }
    public BankRequest readBank(UUID id,Authentication auth) {
        User user=users.requireConfigured(auth);
        GroupBuy group=groups.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireLeader(group,user);
        return new BankRequest(group.getBankName(),group.getBankAccount(),group.getBankHolder(),24);
    }
    public List<OrderResponse> leaderOrders(UUID id,Authentication auth) {
        User user=users.requireConfigured(auth);
        GroupBuy group=groups.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireLeader(group,user);
        return orders.findByGroupBuy_IdOrderByCreatedAtDesc(id).stream().map(this::toResponse).toList();
    }
    @Transactional
    public OrderResponse confirm(UUID id,Authentication auth) {
        User user=users.requireConfigured(auth);
        GroupBuyOrder order=orders.lockById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireLeader(order.getGroupBuy(),user);
        if(order.getStatus()!=OrderStatus.PENDING || order.getPaymentDeadline()==null || !Instant.now().isBefore(order.getPaymentDeadline()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"공구 계좌 설정과 주문 상태·입금 기한을 확인해 주세요.");
        order.confirmPayment();return toResponse(order);
    }
    @Transactional
    public OrderResponse cancel(UUID id,Authentication auth) {
        User user=users.requireConfigured(auth);
        GroupBuyOrder order=orders.lockById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if(!order.getParticipant().getId().equals(user.getId())) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if(order.getStatus()!=OrderStatus.PENDING) throw new ResponseStatusException(HttpStatus.CONFLICT);
        release(order,"참여자 미입금 주문 취소");return toResponse(order);
    }
    @Transactional
    public OrderResponse leaderCancel(UUID id, LeaderCancelRequest request, Authentication auth) {
        User user=users.requireConfigured(auth);
        GroupBuyOrder order=orders.lockById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireLeader(order.getGroupBuy(),user);
        if (order.getStatus()!=OrderStatus.PENDING)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"입금 대기 주문만 취소할 수 있습니다.");
        if (request.reason()==null || request.reason().isBlank() || request.reason().length()>500)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"취소 사유를 1~500자로 입력해 주세요.");
        release(order,request.reason().strip());
        return toResponse(order);
    }
    @Transactional
    public void expire(UUID id) {
        GroupBuyOrder order=orders.lockById(id).orElse(null);
        if(order!=null && order.getStatus()==OrderStatus.PENDING && order.getPaymentDeadline()!=null && !Instant.now().isBefore(order.getPaymentDeadline())) release(order,"입금 기한 경과 자동 취소");
    }
    private void release(GroupBuyOrder order, String reason) {
        releaseReservation(order);
        order.cancelPayment(reason,Instant.now());
    }
    void completePaidRefund(GroupBuyOrder order){
        if(order.getStatus()!=OrderStatus.CONFIRMED)throw new ResponseStatusException(HttpStatus.CONFLICT);
        releaseReservation(order);order.finishRefund("공구장 수동 환불 완료",Instant.now());
    }
    private void releaseReservation(GroupBuyOrder order) {
        List<OrderItem> lines=items.findByOrder_IdOrderByProduct_IdAsc(order.getId());
        var locked=products.lockAllByIdInOrderById(lines.stream().map(line -> line.getProduct().getId()).sorted().toList());
        Map<UUID,Product> byId=new HashMap<>();locked.forEach(p -> byId.put(p.getId(),p));
        for(OrderItem line:lines) byId.get(line.getProduct().getId()).release(line.getQuantity());
    }
    private OrderResponse toResponse(GroupBuyOrder order) {
        List<OrderItem> orderItems = items.findByOrder_IdOrderByProduct_IdAsc(order.getId());
        Shipment address = shipments.findByOrder_Id(order.getId()).orElse(null);
        return OrderResponse.from(order, orderItems, address, recruitment.inspect(order.getGroupBuy()).progress());
    }

    private static void validateRequest(CreateRequest request) {
        if (request.items() == null || request.items().isEmpty() || request.items().size() > 100
            || request.items().stream().anyMatch(item -> item == null || item.productId() == null
                || item.quantity() == null || item.quantity() < 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "상품을 한 개 이상 선택하고 수량을 확인해 주세요.");
        }
        if (request.items().stream().map(ItemRequest::productId).distinct().count() != request.items().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "같은 상품은 한 번만 선택해 주세요.");
        }
    }

    private static boolean sameRequest(CreateRequest request, List<OrderItem> existingItems) {
        Map<UUID, Integer> expected = new HashMap<>();
        request.items().forEach(item -> expected.put(item.productId(), item.quantity()));
        Map<UUID, Integer> actual = new HashMap<>();
        existingItems.forEach(item -> actual.put(item.getProduct().getId(), item.getQuantity()));
        return expected.equals(actual);
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
    private static String fingerprint(UUID groupId,CreateRequest request){
        try{
            var buffer=new java.io.ByteArrayOutputStream();var out=new java.io.DataOutputStream(buffer);
            out.writeUTF(groupId.toString());out.writeInt(request.items().size());
            for(var item:request.items().stream().sorted(java.util.Comparator.comparing(ItemRequest::productId)).toList()){out.writeUTF(item.productId().toString());out.writeInt(item.quantity());}
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(buffer.toByteArray()));
        }catch(java.io.IOException|java.security.NoSuchAlgorithmException failure){throw new IllegalStateException("Cannot identify order request");}
    }

    private record ReservedLine(Product product, int quantity, BigDecimal unitPrice) {}
}
