package com.moagonggu.backend.order;

import com.moagonggu.backend.domain.enums.AllocationMethod;
import com.moagonggu.backend.domain.enums.DeliveryMethod;
import com.moagonggu.backend.domain.enums.LogisticsStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SecondPaymentController {
    public record RecipientRequest(
        @NotNull DeliveryMethod deliveryMethod,
        @NotBlank @Size(max = 80) String recipientName,
        @NotBlank @Size(max = 32) String recipientPhone,
        @Size(max = 20) String postalCode,
        @Size(max = 255) String addressLine1,
        @Size(max = 255) String addressLine2,
        @Size(max = 120) String storeName,
        @Size(max = 255) String storeAddress,
        @Size(max = 100) String storeId
    ) {
        SecondPaymentService.RecipientRequest toServiceRequest() {
            return new SecondPaymentService.RecipientRequest(deliveryMethod, recipientName, recipientPhone,
                postalCode, addressLine1, addressLine2, storeName, storeAddress, storeId);
        }
    }

    public record Adjustment(
        @NotBlank @Size(max = 100) String label,
        long amount,
        @Size(max = 500) String description
    ) {
        SecondPaymentService.AdjustmentRequest toServiceRequest() {
            return new SecondPaymentService.AdjustmentRequest(label, amount, description);
        }
    }

    public record OrderCost(UUID orderId, long domesticFee, @Size(max = 50) List<@Valid Adjustment> adjustments) {
        SecondPaymentService.OrderCost toServiceRequest() {
            return new SecondPaymentService.OrderCost(orderId, domesticFee,
                adjustments == null ? List.of() : adjustments.stream().map(Adjustment::toServiceRequest).toList());
        }
    }

    public record Allocation(UUID orderId, long amount) {
        SecondPaymentService.Allocation toServiceRequest() {
            return new SecondPaymentService.Allocation(orderId, amount);
        }
    }

    public record PublishRequest(
        long internationalTotal,
        @NotNull AllocationMethod allocationMethod,
        List<@Valid Allocation> manualAllocations,
        @NotNull List<@Valid OrderCost> orderCosts,
        @Min(1) @Max(168)
        int paymentHours,
        @Size(max = 500) String correctionReason
    ) {
        SecondPaymentService.PublishRequest toServiceRequest() {
            return new SecondPaymentService.PublishRequest(internationalTotal, allocationMethod,
                manualAllocations == null ? null : manualAllocations.stream().map(Allocation::toServiceRequest).toList(),
                orderCosts == null ? null : orderCosts.stream().map(OrderCost::toServiceRequest).toList(),
                paymentHours, correctionReason);
        }
    }

    public record LogisticsRequest(@NotNull LogisticsStatus status) {}
    public record ConfirmPaymentRequest(@NotBlank String confirmation) {}

    private final SecondPaymentService service;

    public SecondPaymentController(SecondPaymentService service) {
        this.service = service;
    }

    @GetMapping("/api/me/orders/{orderId}/second-payment")
    public SecondPaymentService.ParticipantView participant(
        @PathVariable UUID orderId, Authentication authentication
    ) {
        return service.participant(orderId, authentication);
    }

    @PutMapping("/api/me/orders/{orderId}/recipient")
    public SecondPaymentService.PaymentView recipient(
        @PathVariable UUID orderId,
        @Valid @RequestBody RecipientRequest request,
        Authentication authentication
    ) {
        return service.submitRecipient(orderId, request.toServiceRequest(), authentication);
    }

    @GetMapping("/api/me/group-buys/{groupBuyId}/second-payments")
    public SecondPaymentService.HostView host(
        @PathVariable UUID groupBuyId, Authentication authentication
    ) {
        return service.host(groupBuyId, authentication);
    }

    @PatchMapping("/api/me/group-buys/{groupBuyId}/logistics")
    public SecondPaymentService.LogisticsView advanceLogistics(
        @PathVariable UUID groupBuyId,
        @Valid @RequestBody LogisticsRequest request,
        Authentication authentication
    ) {
        return service.advanceLogistics(groupBuyId, request.status(), authentication);
    }

    @PostMapping("/api/me/group-buys/{groupBuyId}/second-payments")
    public SecondPaymentService.HostView publish(
        @PathVariable UUID groupBuyId,
        @Valid @RequestBody PublishRequest request,
        Authentication authentication
    ) {
        return service.publish(groupBuyId, request.toServiceRequest(), authentication);
    }

    @PostMapping("/api/me/orders/{orderId}/second-payment/confirm-payment")
    public SecondPaymentService.PaymentView confirmPayment(
        @PathVariable UUID orderId, Authentication authentication
    ) {
        return service.confirmPayment(orderId, authentication);
    }

    @PostMapping("/api/me/orders/{orderId}/second-payment/report")
    public SecondPaymentService.PaymentView reportPayment(
        @PathVariable UUID orderId, Authentication authentication
    ) {
        return service.reportPayment(orderId, authentication);
    }
}
