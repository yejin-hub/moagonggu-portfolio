package com.moagonggu.backend.order;

import static com.moagonggu.backend.order.OrderDtos.*;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
public class OrderController {
    private final OrderService orders;
    public OrderController(OrderService orders) { this.orders = orders; }

    @GetMapping("/api/group-buys/{id}/my-order")
    public ResponseEntity<OrderResponse> existing(@PathVariable UUID id,Authentication auth) {
        return orders.findMineForGroup(id,auth).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }
    @GetMapping("/api/me/group-buys/{id}/orders/{orderId}")
    public OrderResponse leaderOrder(@PathVariable UUID id,@PathVariable UUID orderId,Authentication auth) {
        return orders.leaderOrder(id,orderId,auth);
    }

    @GetMapping("/api/group-buys/{id}/order-policy")
    public OrderService.OrderPolicy policy(@PathVariable UUID id, Authentication auth) { return orders.policy(id,auth); }

    @PostMapping("/api/group-buys/{groupBuyId}/orders")
    public ResponseEntity<OrderResponse> create(@PathVariable UUID groupBuyId,
        @Valid @RequestBody CreateRequest request, Authentication authentication) {
        OrderResponse response = orders.create(groupBuyId, request, authentication);
        return ResponseEntity.created(URI.create("/api/me/orders/" + response.id())).body(response);
    }

    @GetMapping("/api/me/group-buys/{id}/bank")
    public OrderService.BankRequest bank(@PathVariable UUID id,Authentication auth) { return orders.readBank(id,auth); }
    @PutMapping("/api/me/group-buys/{id}/bank")
    public OrderService.BankRequest bank(@PathVariable UUID id,@Valid @RequestBody OrderService.BankRequest request,Authentication auth) { return orders.configureBank(id,request,auth); }
    @GetMapping("/api/me/group-buys/{id}/orders")
    public List<OrderResponse> leaderOrders(@PathVariable UUID id,Authentication auth) { return orders.leaderOrders(id,auth); }
    @PostMapping("/api/me/orders/{id}/confirm-payment")
    public OrderResponse confirm(@PathVariable UUID id,Authentication auth) { return orders.confirm(id,auth); }
    @PostMapping("/api/me/orders/{id}/cancel")
    public OrderResponse cancel(@PathVariable UUID id,Authentication auth) { return orders.cancel(id,auth); }
    @PostMapping("/api/me/orders/{id}/leader-cancel")
    public OrderResponse leaderCancel(@PathVariable UUID id,@Valid @RequestBody LeaderCancelRequest request,Authentication auth) {
        return orders.leaderCancel(id,request,auth);
    }
    @GetMapping("/api/me/orders")
    public List<OrderResponse> findMine(Authentication authentication) {
        return orders.findMine(authentication);
    }

    @GetMapping("/api/me/orders/{orderId}")
    public OrderResponse findMine(@PathVariable UUID orderId, Authentication authentication) {
        return orders.findMine(orderId, authentication);
    }
}
