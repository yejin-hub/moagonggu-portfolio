package com.moagonggu.backend.groupbuy;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class InterestServiceTests {
    private final CurrentUserResolver currentUsers = mock(CurrentUserResolver.class);
    private final UserRepository users = mock(UserRepository.class);
    private final GroupBuyRepository groups = mock(GroupBuyRepository.class);
    private final GroupBuyFavoriteRepository favorites = mock(GroupBuyFavoriteRepository.class);
    private final HostFollowRepository follows = mock(HostFollowRepository.class);
    private final RecentGroupViewRepository recent = mock(RecentGroupViewRepository.class);
    private final GroupBuyService groupBuys = mock(GroupBuyService.class);
    private final Authentication auth = mock(Authentication.class);
    private final User member = user("member@test", "member");
    private final User host = user("host@test", "host");
    private final GroupBuy group = new GroupBuy("group", null, host, GroupBuyStatus.CLOSED,
        Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600), GroupBuyType.ORDER);
    private InterestService service;

    @BeforeEach void setUp() {
        ReflectionTestUtils.setField(group, "id", UUID.randomUUID());
        when(currentUsers.requireConfigured(auth)).thenReturn(member);
        when(groups.findByIdAndDeletedAtIsNull(group.getId())).thenReturn(Optional.of(group));
        service = new InterestService(currentUsers, users, groups, favorites, follows, recent, groupBuys);
    }

    @Test void favoriteIsIdempotentAndScopedToCurrentUser() {
        when(favorites.existsByUser_IdAndGroupBuy_Id(member.getId(), group.getId())).thenReturn(false, true);
        assertTrue(service.favorite(group.getId(), auth).active());
        assertTrue(service.favorite(group.getId(), auth).active());
        verify(favorites, times(1)).save(any(GroupBuyFavorite.class));
        verify(favorites, times(2)).existsByUser_IdAndGroupBuy_Id(member.getId(), group.getId());
    }

    @Test void closedGroupRemainsInFavoriteList() {
        GroupBuyFavorite favorite = new GroupBuyFavorite(member, group);
        ReflectionTestUtils.setField(favorite, "createdAt", Instant.now());
        var summary = new GroupBuyDtos.Summary(group.getId(), "group", null, GroupBuyType.ORDER,
            GroupBuyStatus.CLOSED, GroupBuyProgressStatus.RECRUITMENT_CLOSED, 0,
            group.getRecruitmentStartsAt(), group.getRecruitmentEndsAt(), Instant.now(), null, null);
        when(favorites.findByUser_IdOrderByCreatedAtDesc(member.getId())).thenReturn(List.of(favorite));
        when(groupBuys.summary(group)).thenReturn(summary);
        assertEquals(GroupBuyStatus.CLOSED, service.favorites(auth).get(0).groupBuy().status());
    }

    @Test void selfFollowIsRejectedAndDuplicateFollowIsNotInserted() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.follow(member.getId(), auth));
        assertEquals(400, error.getStatusCode().value());
        when(users.findById(host.getId())).thenReturn(Optional.of(host));
        when(follows.existsByFollower_IdAndHost_Id(member.getId(), host.getId())).thenReturn(true);
        assertTrue(service.follow(host.getId(), auth).active());
        verify(follows, never()).save(any());
    }

    @Test void repeatedViewTouchesExistingRecordAndDeletesEverythingAfterTwenty() {
        RecentGroupView viewed = new RecentGroupView(member, group, Instant.now().minusSeconds(60));
        when(recent.findByUser_IdAndGroupBuy_Id(member.getId(), group.getId())).thenReturn(Optional.of(viewed));
        List<RecentGroupView> rows = new ArrayList<>();
        for (int index = 0; index < 21; index++) rows.add(new RecentGroupView(member, group, Instant.now().minusSeconds(index)));
        when(recent.findByUser_IdOrderByViewedAtDesc(member.getId())).thenReturn(rows);
        service.recordView(group.getId(), auth);
        verify(recent).save(viewed);
        verify(recent).deleteAll(argThat(values ->
            java.util.stream.StreamSupport.stream(values.spliterator(), false).count() == 1));
        assertTrue(viewed.getViewedAt().isAfter(Instant.now().minusSeconds(5)));
    }

    @Test void deletesOnlyCurrentUsersRecentView() {
        service.deleteRecent(group.getId(), auth);
        verify(recent).deleteByUser_IdAndGroupBuy_Id(member.getId(), group.getId());
        service.clearRecent(auth);
        verify(recent).deleteByUser_Id(member.getId());
    }

    private static User user(String email, String name) {
        User value = new User(email, name, null, UserStatus.ACTIVE);
        ReflectionTestUtils.setField(value, "id", UUID.randomUUID());
        return value;
    }
}
