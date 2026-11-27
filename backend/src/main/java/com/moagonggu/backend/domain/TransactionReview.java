package com.moagonggu.backend.domain;

import com.moagonggu.backend.domain.enums.ReviewDirection;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "transaction_reviews", uniqueConstraints =
    @UniqueConstraint(name = "uk_transaction_reviews_order_direction", columnNames = {"order_id", "direction"}))
public class TransactionReview extends AuditableEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private GroupBuyOrder order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reviewer_id", nullable = false)
    private User reviewer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reviewee_id", nullable = false)
    private User reviewee;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReviewDirection direction;

    @Column(nullable = false)
    @JdbcTypeCode(SqlTypes.SMALLINT)
    private int rating;

    @Column(length = 1000)
    private String content;

    @Column(name = "transaction_completed_at", nullable = false, updatable = false)
    private Instant transactionCompletedAt;

    @Column(name = "submission_deadline_at", nullable = false, updatable = false)
    private Instant submissionDeadlineAt;

    protected TransactionReview() {}

    public TransactionReview(GroupBuyOrder order, User reviewer, User reviewee, ReviewDirection direction,
            int rating, String content, Instant transactionCompletedAt) {
        this.order = order;
        this.reviewer = reviewer;
        this.reviewee = reviewee;
        this.direction = direction;
        this.rating = rating;
        this.content = content;
        this.transactionCompletedAt = transactionCompletedAt;
        this.submissionDeadlineAt = transactionCompletedAt.plus(14, ChronoUnit.DAYS);
    }

    public UUID getId() { return id; }
    public GroupBuyOrder getOrder() { return order; }
    public User getReviewer() { return reviewer; }
    public User getReviewee() { return reviewee; }
    public ReviewDirection getDirection() { return direction; }
    public int getRating() { return rating; }
    public String getContent() { return content; }
    public Instant getTransactionCompletedAt() { return transactionCompletedAt; }
    public Instant getSubmissionDeadlineAt() { return submissionDeadlineAt; }
}
