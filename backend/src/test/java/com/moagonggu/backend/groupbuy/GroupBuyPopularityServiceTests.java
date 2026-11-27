package com.moagonggu.backend.groupbuy;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.*;
import com.moagonggu.backend.storage.ImageService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

class GroupBuyPopularityServiceTests {
    private final GroupBuyRepository groups = mock(GroupBuyRepository.class);
    private final GroupBuyOrderRepository orders = mock(GroupBuyOrderRepository.class);
    private final GroupBuyFavoriteRepository favorites = mock(GroupBuyFavoriteRepository.class);
    private final RecruitmentState recruitment = mock(RecruitmentState.class);
    private final GroupBuyService service = new GroupBuyService(groups, orders, mock(ProductRepository.class),
        mock(CurrentUserResolver.class), mock(UserRepository.class), mock(ImageService.class),
        mock(CategoryRepository.class), recruitment, favorites);

    @Test void progressFilterKeepsJavaRankingAndZeroScoreGroups() {
        Instant created = Instant.parse("2026-11-01T00:00:00Z");
        GroupBuy older = group("older", created.minusSeconds(60), "00000000-0000-0000-0000-000000000001");
        GroupBuy newer = group("newer", created, "00000000-0000-0000-0000-000000000002");
        GroupBuy tiedId = group("tied", created, "00000000-0000-0000-0000-000000000003");
        GroupBuy zero = group("zero", created.plusSeconds(60), "00000000-0000-0000-0000-000000000004");
        when(groups.findAll(any(Specification.class), any(Sort.class)))
            .thenReturn(List.of(zero, tiedId, newer, older));
        for (GroupBuy group : List.of(older, newer, tiedId, zero))
            when(recruitment.inspect(group)).thenReturn(new RecruitmentState.Snapshot(
                GroupBuyProgressStatus.RECRUITING, Map.of(), 1));
        var favoriteCounts = List.of(favorite(older.getId(), 4),
            favorite(newer.getId(), 1), favorite(tiedId.getId(), 1));
        var orderCounts = List.of(order(newer.getId(), 1), order(tiedId.getId(), 1));
        when(favorites.countByGroupIds(anyList())).thenReturn(favoriteCounts);
        when(orders.countValidRecentByGroupIds(anyList(), any(), any())).thenReturn(orderCounts);

        var first = service.list(0, 2, GroupBuyStatus.RECRUITING, null, "", null,
            GroupBuyProgressStatus.RECRUITING, "popular");
        var second = service.list(1, 2, GroupBuyStatus.RECRUITING, null, "", null,
            GroupBuyProgressStatus.RECRUITING, "popular");

        assertEquals(List.of(tiedId.getId(), newer.getId()), first.content().stream().map(GroupBuyDtos.Summary::id).toList());
        assertEquals(List.of(older.getId(), zero.getId()), second.content().stream().map(GroupBuyDtos.Summary::id).toList());
        assertEquals(4, first.totalElements());
        assertEquals(2, first.totalPages());
        verify(favorites, times(2)).countByGroupIds(anyList());
        verify(orders, times(2)).countValidRecentByGroupIds(anyList(), any(), any());
        verify(groups, never()).findPopularIds(any(), any(), any(), anyBoolean(), any(), any(), any(), any());
    }

    @Test void basicPopularityUsesDatabasePageOrderAndTotal() {
        GroupBuy first = group("first", Instant.parse("2026-11-01T00:00:00Z"),
            "00000000-0000-0000-0000-000000000001");
        GroupBuy second = group("second", Instant.parse("2026-11-01T00:00:00Z"),
            "00000000-0000-0000-0000-000000000002");
        when(groups.findPopularIds(eq("RECRUITING"), isNull(), eq("%%"), eq(true), isNull(),
            any(), any(), eq(PageRequest.of(0, 2))))
            .thenReturn(new PageImpl<>(List.of(second.getId(), first.getId()), PageRequest.of(0, 2), 4));
        when(groups.findAllById(anyList())).thenReturn(List.of(first, second));
        for (GroupBuy group : List.of(first, second))
            when(recruitment.inspect(group)).thenReturn(new RecruitmentState.Snapshot(
                GroupBuyProgressStatus.RECRUITING, Map.of(), 1));

        var result = service.list(0, 2, GroupBuyStatus.RECRUITING, null, "", null, null, "popular");

        assertEquals(List.of(second.getId(), first.getId()),
            result.content().stream().map(GroupBuyDtos.Summary::id).toList());
        assertEquals(4, result.totalElements());
        assertEquals(2, result.totalPages());
        verify(groups, never()).findAll(any(Specification.class), any(Sort.class));
        verifyNoInteractions(favorites, orders);
    }

    @Test void rejectsUnknownSortWithoutQueryingDatabase() {
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> service.list(0, 12, null, null, "", null, null, "random"));
        verifyNoInteractions(groups);
    }

    private static GroupBuy group(String title, Instant createdAt, String id) {
        GroupBuy group = new GroupBuy(title, null, mock(User.class), GroupBuyStatus.RECRUITING,
            createdAt.minusSeconds(60), createdAt.plusSeconds(3600), GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group, "id", UUID.fromString(id));
        ReflectionTestUtils.setField(group, "createdAt", createdAt);
        return group;
    }
    private static GroupBuyFavoriteRepository.GroupCount favorite(UUID id, long count) {
        var result = mock(GroupBuyFavoriteRepository.GroupCount.class);
        when(result.getGroupId()).thenReturn(id); when(result.getTotal()).thenReturn(count);
        return result;
    }
    private static GroupBuyOrderRepository.GroupCount order(UUID id, long count) {
        var result = mock(GroupBuyOrderRepository.GroupCount.class);
        when(result.getGroupId()).thenReturn(id); when(result.getTotal()).thenReturn(count);
        return result;
    }
}
