package com.moagonggu.backend.inquiry;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InquiryController {
    public record MessageRequest(@NotBlank @Size(max = 3000) String content) {}

    private final InquiryService inquiries;

    public InquiryController(InquiryService inquiries) {
        this.inquiries = inquiries;
    }

    @GetMapping("/api/me/orders/{orderId}/inquiries")
    public InquiryService.OrderInquiryList orderInquiries(@PathVariable UUID orderId,
            Authentication authentication) {
        return inquiries.listForOrder(orderId, authentication);
    }

    @PostMapping("/api/me/orders/{orderId}/inquiries")
    public ResponseEntity<InquiryService.InquiryView> create(@PathVariable UUID orderId,
            @Valid @RequestBody MessageRequest request, Authentication authentication) {
        var result = inquiries.create(orderId, request.content(), authentication);
        return ResponseEntity.created(URI.create("/api/me/orders/" + orderId + "/inquiries")).body(result);
    }

    @PostMapping("/api/me/orders/{orderId}/inquiries/{inquiryId}/answer")
    public InquiryService.InquiryView answer(@PathVariable UUID orderId, @PathVariable UUID inquiryId,
            @Valid @RequestBody MessageRequest request, Authentication authentication) {
        return inquiries.answer(orderId, inquiryId, request.content(), authentication);
    }

    @GetMapping("/api/me/group-buys/{groupId}/inquiries")
    public InquiryService.GroupInquiryList groupInquiries(@PathVariable UUID groupId,
            Authentication authentication) {
        return inquiries.listForGroup(groupId, authentication);
    }
}
