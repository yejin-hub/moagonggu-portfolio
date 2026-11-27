package com.moagonggu.backend.groupbuy;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.*;
import com.moagonggu.backend.storage.ImageService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

class SearchDiscoveryServiceTests {
    private final GroupBuyRepository groups = mock(GroupBuyRepository.class);
    private final CategoryRepository categories = mock(CategoryRepository.class);
    private GroupBuyService service;

    @BeforeEach void setUp() {
        service = new GroupBuyService(groups, mock(GroupBuyOrderRepository.class), mock(ProductRepository.class),
            mock(CurrentUserResolver.class), mock(UserRepository.class), mock(ImageService.class), categories);
    }

    @Test void autocompleteReturnsActualTitlesAndCapsResults() {
        GroupBuy exact = group("사과 공동구매"); GroupBuy later = group("유기농 사과즙");
        when(groups.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(later, exact)));
        var result = service.autocomplete("사과", GroupBuyStatus.RECRUITING, null);
        assertEquals(List.of("사과 공동구매", "유기농 사과즙"), result.stream().map(GroupBuyDtos.SearchSuggestion::title).toList());
        verify(groups).findAll(any(org.springframework.data.jpa.domain.Specification.class),
            argThat((Pageable page) -> page.getPageSize() == 20));
    }

    @Test void similarSearchKeepsConfidentTypoMatchAndRejectsUnrelatedTitle() {
        GroupBuy close = group("사과집 공동구매"); GroupBuy unrelated = group("바나나 한 상자");
        when(groups.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(unrelated, close)));
        var result = service.similar("사과즙", GroupBuyStatus.RECRUITING, null);
        assertEquals(1, result.size()); assertEquals(close.getId(), result.get(0).id());
    }

    private static GroupBuy group(String title) {
        GroupBuy value = new GroupBuy(title, null, mock(com.moagonggu.backend.domain.User.class),
            GroupBuyStatus.RECRUITING, Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600), GroupBuyType.ORDER);
        ReflectionTestUtils.setField(value, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(value, "createdAt", Instant.now());
        return value;
    }
}
