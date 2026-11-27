package com.moagonggu.backend.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/me/group-buys/{groupId}/recipients")
public class RecipientCollectionController {
    public record DeadlineRequest(@NotNull Instant deadline) {}
    public record ExclusionRequest(@NotBlank @Size(max = 500) String reason) {}
    private final RecipientCollectionService service;
    public RecipientCollectionController(RecipientCollectionService service) { this.service = service; }

    @GetMapping public RecipientCollectionService.View list(@PathVariable UUID groupId, Authentication auth) {
        return service.host(groupId, auth);
    }
    @PutMapping("/deadline") public RecipientCollectionService.View deadline(@PathVariable UUID groupId,
        @Valid @RequestBody DeadlineRequest request, Authentication auth) {
        return service.setDeadline(groupId, request.deadline(), auth);
    }
    @PostMapping("/{orderId}/reminders") public RecipientCollectionService.View remind(@PathVariable UUID groupId,
        @PathVariable UUID orderId, Authentication auth) { return service.remind(groupId, orderId, auth); }
    @PostMapping("/reminders") public RecipientCollectionService.View remindAll(@PathVariable UUID groupId,
        Authentication auth) { return service.remindAll(groupId, auth); }
    @PostMapping("/{orderId}/exclude") public RecipientCollectionService.View exclude(@PathVariable UUID groupId,
        @PathVariable UUID orderId, @Valid @RequestBody ExclusionRequest request, Authentication auth) {
        return service.exclude(groupId, orderId, request.reason(), auth);
    }
    @PostMapping("/{orderId}/allow") public RecipientCollectionService.View allow(@PathVariable UUID groupId,
        @PathVariable UUID orderId, Authentication auth) { return service.allow(groupId, orderId, auth); }
}
