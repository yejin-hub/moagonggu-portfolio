package com.moagonggu.backend.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moagonggu.backend.domain.MemberNotification;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.UserStatus;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.repository.MemberNotificationRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class MemberNotificationServiceTests {
    private final MemberNotificationRepository repository = org.mockito.Mockito.mock(MemberNotificationRepository.class);
    private final CurrentUserResolver users = org.mockito.Mockito.mock(CurrentUserResolver.class);
    private final Authentication authentication = org.mockito.Mockito.mock(Authentication.class);
    private final User owner = new User("owner@example.test", "Owner", null, UserStatus.ACTIVE);
    private final UUID ownerId = UUID.randomUUID();
    private final MemberNotificationService service = new MemberNotificationService(repository, users);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(owner, "id", ownerId);
        when(users.requireConfigured(authentication)).thenReturn(owner);
    }

    @Test
    void aMemberCannotMarkAnotherMembersNotificationRead() {
        UUID notificationId = UUID.randomUUID();
        when(repository.findByIdAndRecipient_Id(notificationId, ownerId)).thenReturn(Optional.empty());

        ResponseStatusException failure = assertThrows(ResponseStatusException.class,
            () -> service.markRead(notificationId, authentication));

        assertEquals(HttpStatus.NOT_FOUND, failure.getStatusCode());
        verify(repository).findByIdAndRecipient_Id(notificationId, ownerId);
    }

    @Test
    void repeatedEventKeysDoNotCreateDuplicateNotifications() {
        when(repository.existsByEventKey("event-1")).thenReturn(true);

        service.notifyOnce(owner, "event-1", "Title", "Content", "/mypage/orders/order-1");

        verify(repository, never()).save(any(MemberNotification.class));
    }

    @Test
    void notificationTargetsMustRemainOnTheSite() {
        assertThrows(IllegalArgumentException.class,
            () -> service.notifyOnce(owner, "event-2", "Title", "Content", "//external.example"));
        verify(repository, never()).save(any(MemberNotification.class));
    }

    @Test
    void existingEventKeysAreClassifiedForTheInbox() {
        assertEquals(MemberNotificationService.NotificationType.DEADLINE, MemberNotificationService.typeOf("group-deadline:g:e:u"));
        assertEquals(MemberNotificationService.NotificationType.ANNOUNCEMENT, MemberNotificationService.typeOf("group-announcement:a:u"));
        assertEquals(MemberNotificationService.NotificationType.INQUIRY, MemberNotificationService.typeOf("order-inquiry:new:i"));
        assertEquals(MemberNotificationService.NotificationType.SHIPPING, MemberNotificationService.typeOf("shipment-shipped:o"));
        assertEquals(MemberNotificationService.NotificationType.REVIEW, MemberNotificationService.typeOf("review-available:o"));
    }
}
