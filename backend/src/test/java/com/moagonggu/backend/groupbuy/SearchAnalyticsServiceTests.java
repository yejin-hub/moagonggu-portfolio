package com.moagonggu.backend.groupbuy;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.moagonggu.backend.auth.MemberPrincipal;
import com.moagonggu.backend.domain.GroupBuySearchEvent;
import com.moagonggu.backend.repository.GroupBuySearchEventRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;

class SearchAnalyticsServiceTests {
    private final GroupBuySearchEventRepository events = mock(GroupBuySearchEventRepository.class);
    private final SearchAnalyticsService service = new SearchAnalyticsService(events);

    @Test void repeatedSearchBySameMemberIsStoredOnlyOncePerDayWithoutRawIdentity() {
        Authentication authentication = mock(Authentication.class);
        UUID userId = UUID.randomUUID();
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn(new MemberPrincipal(userId, "member"));
        when(events.existsBySearcherHashAndNormalizedQueryAndSearchedOn(anyString(), eq("apple deal"), any()))
            .thenReturn(false, true);
        HttpServletRequest request = mock(HttpServletRequest.class);

        service.record("  Apple   DEAL  ", authentication, request);
        service.record("apple deal", authentication, request);

        ArgumentCaptor<GroupBuySearchEvent> captor = ArgumentCaptor.forClass(GroupBuySearchEvent.class);
        verify(events, times(1)).saveAndFlush(captor.capture());
        assertEquals("apple deal", captor.getValue().getNormalizedQuery());
        assertEquals(64, captor.getValue().getSearcherHash().length());
        assertFalse(captor.getValue().getSearcherHash().contains(userId.toString()));
        verify(request, never()).getRemoteAddr();
    }

    @Test void anonymousSearchUsesHashedSessionTokenAndPopularIsLimitedToTen() {
        HttpServletRequest request = mock(HttpServletRequest.class); HttpSession session = mock(HttpSession.class);
        when(request.getSession(true)).thenReturn(session); when(session.getId()).thenReturn("private-session-token");
        when(events.existsBySearcherHashAndNormalizedQueryAndSearchedOn(anyString(), eq("사과"), any())).thenReturn(false);
        service.record("사과", null, request);
        ArgumentCaptor<GroupBuySearchEvent> captor = ArgumentCaptor.forClass(GroupBuySearchEvent.class);
        verify(events).saveAndFlush(captor.capture());
        assertNotEquals("private-session-token", captor.getValue().getSearcherHash());

        GroupBuySearchEventRepository.PopularSearchProjection row = mock(GroupBuySearchEventRepository.PopularSearchProjection.class);
        when(row.getKeyword()).thenReturn("사과"); when(row.getSearchCount()).thenReturn(3L);
        when(events.findPopularSince(any(), any(Pageable.class))).thenReturn(List.of(row));
        assertEquals(new SearchAnalyticsService.PopularSearch("사과", 3), service.popular().get(0));
        verify(events).findPopularSince(any(), argThat(page -> page.getPageSize() == 10));
    }
}
