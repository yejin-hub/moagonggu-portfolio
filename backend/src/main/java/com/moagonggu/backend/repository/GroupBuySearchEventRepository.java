package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.GroupBuySearchEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupBuySearchEventRepository extends JpaRepository<GroupBuySearchEvent, UUID> {
    boolean existsBySearcherHashAndNormalizedQueryAndSearchedOn(String searcherHash, String normalizedQuery, LocalDate searchedOn);

    @Query("""
        select event.normalizedQuery as keyword, count(distinct event.searcherHash) as searchCount
        from GroupBuySearchEvent event
        where event.searchedAt >= :since
        group by event.normalizedQuery
        order by count(distinct event.searcherHash) desc, max(event.searchedAt) desc
        """)
    List<PopularSearchProjection> findPopularSince(@Param("since") Instant since, Pageable pageable);

    interface PopularSearchProjection {
        String getKeyword();
        long getSearchCount();
    }
}
