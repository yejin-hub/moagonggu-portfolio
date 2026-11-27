package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.TransactionReview;
import com.moagonggu.backend.domain.enums.ReviewDirection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransactionReviewRepository extends JpaRepository<TransactionReview, UUID> {
    List<TransactionReview> findByOrder_IdOrderByCreatedAtAsc(UUID orderId);
    boolean existsByOrder_IdAndDirection(UUID orderId, ReviewDirection direction);

    @Query("""
        select review from TransactionReview review
        where review.reviewee.id = :revieweeId
          and (review.submissionDeadlineAt <= :now or exists (
            select other.id from TransactionReview other
            where other.order.id = review.order.id and other.direction <> review.direction
          ))
        order by review.createdAt desc
        """)
    List<TransactionReview> findPublishedForReviewee(@Param("revieweeId") UUID revieweeId,
        @Param("now") java.time.Instant now);
}
