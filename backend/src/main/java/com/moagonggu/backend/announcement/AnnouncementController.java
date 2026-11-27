package com.moagonggu.backend.announcement;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AnnouncementController {
    public record AnnouncementRequest(@NotBlank @Size(max = 100) String title,
        @NotBlank @Size(max = 3000) String content) {}

    private final AnnouncementService announcements;

    public AnnouncementController(AnnouncementService announcements) {
        this.announcements = announcements;
    }

    @GetMapping("/api/group-buys/{groupId}/announcements")
    public AnnouncementService.AnnouncementList list(@PathVariable UUID groupId, Authentication authentication) {
        return announcements.list(groupId, authentication);
    }

    @PostMapping("/api/group-buys/{groupId}/announcements")
    public ResponseEntity<AnnouncementService.AnnouncementView> create(@PathVariable UUID groupId,
            @Valid @RequestBody AnnouncementRequest request, Authentication authentication) {
        var result = announcements.create(groupId, request.title(), request.content(), authentication);
        return ResponseEntity.created(URI.create("/api/group-buys/" + groupId + "/announcements"))
            .body(result);
    }

    @PutMapping("/api/group-buys/{groupId}/announcements/{announcementId}")
    public AnnouncementService.AnnouncementView update(@PathVariable UUID groupId,
            @PathVariable UUID announcementId, @Valid @RequestBody AnnouncementRequest request,
            Authentication authentication) {
        return announcements.update(groupId, announcementId, request.title(), request.content(), authentication);
    }

    @DeleteMapping("/api/group-buys/{groupId}/announcements/{announcementId}")
    public ResponseEntity<Void> delete(@PathVariable UUID groupId, @PathVariable UUID announcementId,
            Authentication authentication) {
        announcements.delete(groupId, announcementId, authentication);
        return ResponseEntity.noContent().build();
    }
}
