package com.moagonggu.backend.groupbuy;

import com.moagonggu.backend.auth.EmailAccountService;
import com.moagonggu.backend.auth.MemberPrincipal;
import com.moagonggu.backend.domain.GroupBuySearchEvent;
import com.moagonggu.backend.repository.GroupBuySearchEventRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.time.*;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SearchAnalyticsService {
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    private final GroupBuySearchEventRepository events;
    public SearchAnalyticsService(GroupBuySearchEventRepository events) { this.events = events; }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String query, Authentication authentication, HttpServletRequest request) {
        String display = query == null ? "" : query.strip().replaceAll("\\s+", " ");
        if (display.isBlank() || display.length() > 200) return;
        String normalized = display.toLowerCase(Locale.ROOT);
        String identity = authentication != null && authentication.isAuthenticated()
            && authentication.getPrincipal() instanceof MemberPrincipal principal
            ? "member:" + principal.userId()
            : "session:" + request.getSession(true).getId();
        String searcherHash = EmailAccountService.hash("moagonggu-search:" + identity);
        Instant now = Instant.now();
        LocalDate today = now.atZone(KOREA).toLocalDate();
        if (!events.existsBySearcherHashAndNormalizedQueryAndSearchedOn(searcherHash, normalized, today))
            events.saveAndFlush(new GroupBuySearchEvent(display, normalized, searcherHash, today, now));
    }

    @Transactional(readOnly = true)
    public List<PopularSearch> popular() {
        Instant since = Instant.now().minus(Duration.ofDays(7));
        return events.findPopularSince(since, PageRequest.of(0, 10)).stream()
            .map(row -> new PopularSearch(row.getKeyword(), row.getSearchCount())).toList();
    }

    public record PopularSearch(String keyword, long searchCount) {}
}
