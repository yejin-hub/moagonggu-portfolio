package com.moagonggu.backend.notification;

import com.moagonggu.backend.domain.MemberNotification;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.repository.MemberNotificationRepository;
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
public class MemberNotificationService {
    public record NotificationView(
        UUID id, NotificationType type, String title, String content, String targetPath, Instant createdAt, Instant readAt
    ) {}
    public enum NotificationType { DEADLINE, PAYMENT, SHIPPING, ANNOUNCEMENT, INQUIRY, REVIEW, GENERAL }
    public record InboxView(List<NotificationView> notifications, long unreadCount) {}

    private final MemberNotificationRepository notifications;
    private final CurrentUserResolver users;

    public MemberNotificationService(MemberNotificationRepository notifications, CurrentUserResolver users) {
        this.notifications = notifications;
        this.users = users;
    }

    public InboxView inbox(Authentication authentication) {
        User user = users.requireConfigured(authentication);
        return new InboxView(notifications.findTop50ByRecipient_IdOrderByCreatedAtDesc(user.getId()).stream()
            .map(MemberNotificationService::view).toList(),
            notifications.countByRecipient_IdAndReadAtIsNull(user.getId()));
    }

    @Transactional
    public NotificationView markRead(UUID notificationId, Authentication authentication) {
        User user = users.requireConfigured(authentication);
        MemberNotification notification = notifications.findByIdAndRecipient_Id(notificationId, user.getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "알림을 찾을 수 없습니다."));
        notification.markRead(Instant.now());
        return view(notification);
    }

    @Transactional
    public long markAllRead(Authentication authentication) {
        User user = users.requireConfigured(authentication);
        notifications.markAllRead(user.getId(), Instant.now());
        return notifications.countByRecipient_IdAndReadAtIsNull(user.getId());
    }

    @Transactional
    public void notifyOnce(User recipient, String eventKey, String title, String content, String targetPath) {
        if (notifications.existsByEventKey(eventKey)) return;
        if (targetPath == null || !targetPath.startsWith("/") || targetPath.startsWith("//")
            || title == null || title.isBlank() || title.length() > 120
            || content == null || content.isBlank() || content.length() > 500) {
            throw new IllegalArgumentException("Invalid notification data");
        }
        notifications.save(new MemberNotification(recipient, eventKey, title, content, targetPath, Instant.now()));
    }

    private static NotificationView view(MemberNotification notification) {
        return new NotificationView(notification.getId(), typeOf(notification.getEventKey()), notification.getTitle(), notification.getContent(),
            notification.getTargetPath(), notification.getCreatedAt(), notification.getReadAt());
    }

    static NotificationType typeOf(String eventKey) {
        if (eventKey == null) return NotificationType.GENERAL;
        if (eventKey.startsWith("group-deadline:")) return NotificationType.DEADLINE;
        if (eventKey.startsWith("group-announcement:")) return NotificationType.ANNOUNCEMENT;
        if (eventKey.startsWith("order-inquiry:")) return NotificationType.INQUIRY;
        if (eventKey.startsWith("shipment-") || eventKey.startsWith("logistics-")
            || eventKey.startsWith("recipient-")) return NotificationType.SHIPPING;
        if (eventKey.startsWith("review-")) return NotificationType.REVIEW;
        if (eventKey.contains("payment")) return NotificationType.PAYMENT;
        return NotificationType.GENERAL;
    }
}
