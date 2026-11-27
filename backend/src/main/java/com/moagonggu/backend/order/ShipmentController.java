package com.moagonggu.backend.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ShipmentController {
    public record CarrierTracking(
        @NotBlank @Size(max = 80) String carrier,
        @NotBlank @Size(max = 100) String trackingNumber
    ) {}

    public record StatusChange(@NotBlank String status) {}

    private final ShipmentService shipments;

    public ShipmentController(ShipmentService shipments) {
        this.shipments = shipments;
    }

    @GetMapping("/api/me/group-buys/{groupId}/shipments")
    public List<ShipmentService.ShipmentView> listForGroup(
        @PathVariable UUID groupId,
        Authentication authentication
    ) {
        return shipments.listForGroup(groupId, authentication);
    }

    @GetMapping("/api/me/orders/{orderId}/shipment")
    public ShipmentService.ShipmentView findMine(
        @PathVariable UUID orderId,
        Authentication authentication
    ) {
        return shipments.findMine(orderId, authentication);
    }

    @PostMapping("/api/me/orders/{orderId}/shipment/receipt-confirmation")
    public ShipmentService.ShipmentView confirmReceipt(@PathVariable UUID orderId,
        Authentication authentication) {
        return shipments.confirmReceipt(orderId, authentication);
    }

    @PostMapping("/api/me/orders/{orderId}/shipment/preparing")
    public ShipmentService.ShipmentView startPreparing(
        @PathVariable UUID orderId,
        Authentication authentication
    ) {
        return shipments.startPreparing(orderId, authentication);
    }

    @PatchMapping("/api/me/orders/{orderId}/shipment")
    public ShipmentService.ShipmentView ship(
        @PathVariable UUID orderId,
        @Valid @RequestBody CarrierTracking request,
        Authentication authentication
    ) {
        return shipments.ship(orderId, request.carrier(), request.trackingNumber(), authentication);
    }

    @PatchMapping("/api/me/orders/{orderId}/shipment/status")
    public ShipmentService.ShipmentView changeStatus(
        @PathVariable UUID orderId,
        @Valid @RequestBody StatusChange request,
        Authentication authentication
    ) {
        if (!"DELIVERED".equals(request.status())) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "배송 완료 상태만 변경할 수 있습니다.");
        }
        return shipments.deliver(orderId, authentication);
    }
}
