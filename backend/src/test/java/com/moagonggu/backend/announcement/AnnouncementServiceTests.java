package com.moagonggu.backend.announcement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyAnnouncement;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.UserStatus;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyAnnouncementRepository;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class AnnouncementServiceTests {
    private final GroupBuyRepository groups = mock(GroupBuyRepository.class);
    private final GroupBuyOrderRepository orders = mock(GroupBuyOrderRepository.class);
    private final GroupBuyAnnouncementRepository announcements = mock(GroupBuyAnnouncementRepository.class);
    private final CurrentUserResolver users = mock(CurrentUserResolver.class);
    private final MemberNotificationService notifications = mock(MemberNotificationService.class);
    private final Authentication authentication = mock(Authentication.class);
    private final UUID groupId = UUID.randomUUID();
    private final UUID announcementId = UUID.randomUUID();
    private final User leader = user("leader@example.test", "공구장");
    private final User participant = user("participant@example.test", "참여자");
    private final User outsider = user("outsider@example.test", "타인");
    private GroupBuy group;
    private GroupBuyAnnouncement announcement;
    private AnnouncementService service;

    @BeforeEach
    void setUp() {
        group = new GroupBuy("공구", null, leader, GroupBuyStatus.RECRUITING,
            Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600), GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group, "id", groupId);
        announcement = new GroupBuyAnnouncement(group, leader, "안내", "공지 내용");
        ReflectionTestUtils.setField(announcement, "id", announcementId);
        ReflectionTestUtils.setField(announcement, "createdAt", Instant.now().minusSeconds(60));
        ReflectionTestUtils.setField(announcement, "updatedAt", Instant.now().minusSeconds(60));
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        when(groups.lockActiveById(groupId)).thenReturn(Optional.of(group));
        when(announcements.findByIdAndGroupBuy_Id(announcementId, groupId)).thenReturn(Optional.of(announcement));
        service = new AnnouncementService(groups, orders, announcements, users, notifications);
    }

    @Test
    void participantCanReadNewestFirstThroughTheScopedRepository() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        GroupBuyOrder order = new GroupBuyOrder(group, participant, OrderStatus.CONFIRMED, BigDecimal.TEN);
        when(orders.findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(groupId, participant.getId(), OrderStatus.CANCELLED))
            .thenReturn(Optional.of(order));
        when(announcements.findByGroupBuy_IdOrderByCreatedAtDesc(groupId)).thenReturn(List.of(announcement));

        var result = service.list(groupId, authentication);
        assertEquals(1, result.announcements().size());
        assertEquals("안내", result.announcements().get(0).title());
        verify(announcements).findByGroupBuy_IdOrderByCreatedAtDesc(groupId);
    }

    @Test
    void leaderCanReadWithoutAnOrder() {
        when(users.requireConfigured(authentication)).thenReturn(leader);
        when(announcements.findByGroupBuy_IdOrderByCreatedAtDesc(groupId)).thenReturn(List.of(announcement));

        var result = service.list(groupId, authentication);

        assertEquals(true, result.canManage());
        assertEquals("공지 내용", result.announcements().get(0).content());
        verifyNoInteractions(orders);
    }

    @Test
    void pendingParticipantCanReadOnlyBeforePaymentDeadline() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        GroupBuyOrder order = new GroupBuyOrder(group, participant, OrderStatus.PENDING, BigDecimal.TEN);
        ReflectionTestUtils.setField(order, "paymentDeadline", Instant.now().plusSeconds(3600));
        when(orders.findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(groupId, participant.getId(), OrderStatus.CANCELLED))
            .thenReturn(Optional.of(order));
        when(announcements.findByGroupBuy_IdOrderByCreatedAtDesc(groupId)).thenReturn(List.of(announcement));

        assertEquals(1, service.list(groupId, authentication).announcements().size());

        ReflectionTestUtils.setField(order, "paymentDeadline", Instant.now().minusSeconds(1));
        assertEquals(HttpStatus.FORBIDDEN,
            assertThrows(ResponseStatusException.class, () -> service.list(groupId, authentication)).getStatusCode());
    }

    @Test
    void createNotifiesEachCurrentParticipantOnceWithADeepLink() {
        when(users.requireConfigured(authentication)).thenReturn(leader);
        when(orders.findDistinctParticipantsForAnnouncements(groupId)).thenReturn(List.of(participant));
        when(announcements.saveAndFlush(any(GroupBuyAnnouncement.class))).thenAnswer(invocation -> {
            GroupBuyAnnouncement saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", announcementId);
            ReflectionTestUtils.setField(saved, "createdAt", Instant.now());
            ReflectionTestUtils.setField(saved, "updatedAt", Instant.now());
            return saved;
        });

        service.create(groupId, "배송 안내", "발송 일정을 확인해 주세요.", authentication);

        verify(notifications).notifyOnce(eq(participant),
            eq("group-announcement:" + announcementId + ":" + participant.getId()),
            eq("새 공구 공지가 등록되었어요"), eq("배송 안내"),
            eq("/group-buys/" + groupId + "#announcement-" + announcementId));
    }

    @Test
    void updateDoesNotResendNotifications() {
        when(users.requireConfigured(authentication)).thenReturn(leader);
        service.update(groupId, announcementId, "수정 안내", "수정된 내용", authentication);
        assertEquals("수정 안내", announcement.getTitle());
        verifyNoInteractions(notifications);
    }

    @Test
    void anotherMemberCannotCreateUpdateOrDeleteAnnouncements() {
        when(users.requireConfigured(authentication)).thenReturn(outsider);
        for (Runnable action : List.<Runnable>of(
            () -> service.create(groupId, "제목", "내용", authentication),
            () -> service.update(groupId, announcementId, "제목", "내용", authentication),
            () -> service.delete(groupId, announcementId, authentication))) {
            assertEquals(HttpStatus.FORBIDDEN,
                assertThrows(ResponseStatusException.class, action::run).getStatusCode());
        }
        verify(announcements, never()).delete(any());
        verifyNoInteractions(notifications);
    }

    @Test
    void nonParticipantCannotReadAnnouncements() {
        when(users.requireConfigured(authentication)).thenReturn(outsider);
        assertEquals(HttpStatus.FORBIDDEN,
            assertThrows(ResponseStatusException.class, () -> service.list(groupId, authentication)).getStatusCode());
        verify(announcements, never()).findByGroupBuy_IdOrderByCreatedAtDesc(groupId);
    }

    @Test
    void cancelledOrderOnlyCannotReadAnnouncements() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        when(orders.findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(groupId, participant.getId(), OrderStatus.CANCELLED))
            .thenReturn(Optional.empty());

        assertEquals(HttpStatus.FORBIDDEN,
            assertThrows(ResponseStatusException.class, () -> service.list(groupId, authentication)).getStatusCode());
        verify(announcements, never()).findByGroupBuy_IdOrderByCreatedAtDesc(groupId);
    }

    private static User user(String email, String name) {
        User user = new User(email, name, null, UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }
}
