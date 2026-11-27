package com.moagonggu.backend.repository;
import com.moagonggu.backend.domain.GroupBuy;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.UUID;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
public interface GroupBuyRepository extends JpaRepository<GroupBuy, UUID>, JpaSpecificationExecutor<GroupBuy> {
    String POPULAR_FILTER = """
        WHERE g.deleted_at IS NULL AND g.status <> 'CANCELLED'
          AND (CAST(:type AS text) IS NULL OR g.type = CAST(:type AS text))
          AND (CAST(:categoryId AS text) IS NULL OR g.category_id IN (
              WITH RECURSIVE descendants(id) AS (
                  SELECT c.id FROM categories c WHERE c.id = CAST(:categoryId AS text)
                  UNION
                  SELECT c.id FROM categories c JOIN descendants d ON c.parent_id = d.id
              ) SELECT id FROM descendants))
          AND (:searchBlank = true OR lower(g.title) LIKE :pattern ESCAPE '\\')
          AND (CAST(:status AS text) IS NULL
               OR (CAST(:status AS text) = 'RECRUITING'
                   AND g.status = 'RECRUITING' AND g.recruitment_starts_at <= :now
                   AND g.recruitment_ends_at > :now
                   AND (NOT EXISTS (SELECT 1 FROM products p WHERE p.group_buy_id = g.id)
                        OR EXISTS (SELECT 1 FROM products p WHERE p.group_buy_id = g.id
                            AND p.stock_quantity > COALESCE((
                                SELECT SUM(oi.quantity) FROM order_items oi JOIN orders o ON o.id = oi.order_id
                                WHERE oi.product_id = p.id AND o.status IN ('CONFIRMED', 'COMPLETED')
                            ), 0))))
               OR (CAST(:status AS text) = 'CLOSED'
                   AND (g.status IN ('FULL', 'CLOSED')
                        OR (g.status = 'RECRUITING' AND g.recruitment_starts_at <= :now
                            AND g.recruitment_ends_at <= :now)))
               OR (CAST(:status AS text) NOT IN ('RECRUITING', 'CLOSED')
                   AND g.status = CAST(:status AS text)))
        """;

    @Query(value = """
        WITH candidates AS (SELECT g.id, g.created_at FROM group_buys g
        """ + POPULAR_FILTER + """
        ), favorite_counts AS (
            SELECT f.group_buy_id, count(*) AS total FROM group_buy_favorites f
            JOIN candidates c ON c.id = f.group_buy_id GROUP BY f.group_buy_id
        ), order_counts AS (
            SELECT o.group_buy_id, count(*) AS total FROM orders o
            JOIN candidates c ON c.id = o.group_buy_id
            WHERE o.created_at >= :since AND o.status <> 'CANCELLED'
              AND (o.status <> 'PENDING' OR o.payment_deadline IS NULL OR o.payment_deadline > :now)
            GROUP BY o.group_buy_id
        )
        SELECT c.id FROM candidates c
        LEFT JOIN favorite_counts f ON f.group_buy_id = c.id
        LEFT JOIN order_counts o ON o.group_buy_id = c.id
        ORDER BY (COALESCE(f.total, 0) + 3 * COALESCE(o.total, 0)) DESC,
                 c.created_at DESC, c.id DESC
        """, countQuery = "SELECT count(*) FROM group_buys g " + POPULAR_FILTER, nativeQuery = true)
    Page<UUID> findPopularIds(@Param("status") String status, @Param("type") String type,
        @Param("pattern") String pattern, @Param("searchBlank") boolean searchBlank,
        @Param("categoryId") String categoryId, @Param("since") Instant since,
        @Param("now") Instant now, Pageable pageable);

    java.util.Optional<GroupBuy> findByLeader_IdAndSubmissionKey(UUID leaderId,UUID submissionKey);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select groupBuy from GroupBuy groupBuy where groupBuy.id = :id and groupBuy.deletedAt is null")
    java.util.Optional<GroupBuy> lockActiveById(@Param("id") UUID id);
    java.util.Optional<GroupBuy> findByIdAndDeletedAtIsNull(UUID id);
    List<GroupBuy> findByLeader_IdAndDeletedAtIsNullOrderByCreatedAtDesc(UUID leaderId);
    long countByLeader_IdAndDeletedAtIsNull(UUID leaderId);
    @Query(value = """
        SELECT g.id FROM group_buys g
        WHERE EXISTS (SELECT 1 FROM products p WHERE p.group_buy_id = g.id)
          AND NOT EXISTS (
            SELECT 1 FROM products p WHERE p.group_buy_id = g.id
              AND p.stock_quantity > COALESCE((
                SELECT SUM(oi.quantity) FROM order_items oi JOIN orders o ON o.id = oi.order_id
                WHERE oi.product_id = p.id AND o.status IN ('CONFIRMED', 'COMPLETED')
              ), 0)
          )
        """, nativeQuery = true)
    List<UUID> findFullyConfirmedIds();
    @Query("""
        select groupBuy.id from GroupBuy groupBuy
        where groupBuy.deletedAt is null
          and groupBuy.status = com.moagonggu.backend.domain.enums.GroupBuyStatus.RECRUITING
          and groupBuy.recruitmentStartsAt <= :now
          and groupBuy.recruitmentEndsAt > :now
          and groupBuy.recruitmentEndsAt <= :cutoff
        order by groupBuy.recruitmentEndsAt asc
        """)
    List<UUID> findDeadlineReminderCandidateIds(@Param("now") Instant now, @Param("cutoff") Instant cutoff);
}
