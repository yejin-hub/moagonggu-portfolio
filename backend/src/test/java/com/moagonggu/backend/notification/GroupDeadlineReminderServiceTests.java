package com.moagonggu.backend.notification;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class GroupDeadlineReminderServiceTests {
    private final GroupBuyRepository groups = mock(GroupBuyRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final GroupBuyFavoriteRepository favorites = mock(GroupBuyFavoriteRepository.class);
    private final MemberNotificationService notifications = mock(MemberNotificationService.class);
    private final UUID groupId = UUID.randomUUID();
    private final User participant = user("participant@test");
    private GroupBuy group;
    private GroupDeadlineReminderService service;

    @BeforeEach void setUp() {
        group = new GroupBuy("마감 임박 공구", null, user("host@test"), GroupBuyStatus.RECRUITING,
            Instant.now().minusSeconds(3600), Instant.now().plusSeconds(23 * 3600), GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group, "id", groupId);
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        when(products.existsAvailableByGroupBuyId(groupId)).thenReturn(true);
        when(favorites.findByGroupBuy_Id(groupId)).thenReturn(List.of(new GroupBuyFavorite(participant, group)));
        service = new GroupDeadlineReminderService(groups, products, favorites, notifications);
    }

    @Test void favoriteReceivesOneStableInternalDeadlineEvent() {
        service.notifyFavorites(groupId);
        ArgumentCaptor<String> event = ArgumentCaptor.forClass(String.class);
        verify(notifications).notifyOnce(eq(participant), event.capture(), eq("찜한 공구 마감 임박"),
            contains("24시간"), eq("/group-buys/" + groupId));
        org.junit.jupiter.api.Assertions.assertTrue(event.getValue().startsWith("group-deadline:" + groupId + ":"));
        org.junit.jupiter.api.Assertions.assertTrue(event.getValue().endsWith(":" + participant.getId()));
    }

    @Test void soldOutOrEndedGroupDoesNotSend() {
        when(products.existsAvailableByGroupBuyId(groupId)).thenReturn(false);
        service.notifyFavorites(groupId); verifyNoInteractions(notifications);
        reset(notifications); when(products.existsAvailableByGroupBuyId(groupId)).thenReturn(true);
        ReflectionTestUtils.setField(group, "recruitmentEndsAt", Instant.now().minusSeconds(1));
        service.notifyFavorites(groupId); verifyNoInteractions(notifications);
    }

    private static User user(String email) {
        User value = new User(email, email, null, UserStatus.ACTIVE);
        ReflectionTestUtils.setField(value, "id", UUID.randomUUID()); return value;
    }
}
