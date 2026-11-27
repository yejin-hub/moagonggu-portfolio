package com.moagonggu.backend.notification;

import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MemberNotificationController {
    private final MemberNotificationService notifications;

    public MemberNotificationController(MemberNotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping("/api/me/notifications")
    public MemberNotificationService.InboxView inbox(Authentication authentication) {
        return notifications.inbox(authentication);
    }

    @PatchMapping("/api/me/notifications/{notificationId}/read")
    public MemberNotificationService.NotificationView markRead(
            @PathVariable UUID notificationId, Authentication authentication) {
        return notifications.markRead(notificationId, authentication);
    }

    @PatchMapping("/api/me/notifications/read-all")
    public long markAllRead(Authentication authentication) {
        return notifications.markAllRead(authentication);
    }
}
