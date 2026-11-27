package com.moagonggu.backend.review;

import com.moagonggu.backend.domain.TransactionReview;
import com.moagonggu.backend.domain.enums.ReviewDirection;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.TransactionReviewRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TrustService {
    public static final int MIN_COMPLETED_TRADES = 5;
    public static final double FULFILLMENT_WEIGHT = 0.70;
    public static final double REVIEW_WEIGHT = 0.30;

    public record PublicReview(UUID id, String groupBuyTitle, String authorNickname,
        int rating, String content, Instant createdAt) {}
    public record TrustSummary(Double trustScore, boolean trustDataSufficient, long completedTransactionCount,
        long deliveryEvidenceCount, long publicReviewCount, Double averageReviewRating,
        List<PublicReview> reviews) {}

    private final GroupBuyOrderRepository orders;
    private final TransactionReviewRepository reviews;

    public TrustService(GroupBuyOrderRepository orders, TransactionReviewRepository reviews) {
        this.orders = orders;
        this.reviews = reviews;
    }

    public TrustSummary forProfile(UUID userId) {
        long completed = orders.countCompletedTradesForLeader(userId);
        long delivered = orders.countDeliveredTradesForLeader(userId);
        List<TransactionReview> publishedParticipantReviews = reviews.findPublishedForReviewee(userId, Instant.now())
            .stream()
            .filter(review -> review.getDirection() == ReviewDirection.PARTICIPANT_TO_LEADER)
            .toList();
        Double averageRating = publishedParticipantReviews.isEmpty() ? null
            : publishedParticipantReviews.stream().mapToInt(TransactionReview::getRating).average().orElseThrow();
        boolean sufficient = completed >= MIN_COMPLETED_TRADES;
        Double score = sufficient ? score(completed, delivered, averageRating) : null;
        List<PublicReview> visible = publishedParticipantReviews.stream().map(TrustService::publicReview).toList();
        return new TrustSummary(score, sufficient, completed, delivered, visible.size(), averageRating, visible);
    }

    /**
     * Fulfillment is 70% and public participant-review quality is 30%.
     * Review quality maps the observed 1..5 range to 0..100 only as one component, never as the whole score.
     * If no public review exists, the score uses fulfillment evidence alone instead of inventing review data.
     */
    static double score(long completed, long delivered, Double averageRating) {
        double fulfillment = 100.0 * delivered / completed;
        if (averageRating == null) return round(fulfillment);
        double reviewQuality = 100.0 * (averageRating - 1.0) / 4.0;
        return round(FULFILLMENT_WEIGHT * fulfillment + REVIEW_WEIGHT * reviewQuality);
    }

    private static double round(double value) {
        return Math.round(Math.max(0.0, Math.min(100.0, value)) * 10.0) / 10.0;
    }

    private static PublicReview publicReview(TransactionReview review) {
        return new PublicReview(review.getId(), review.getOrder().getGroupBuy().getTitle(),
            review.getReviewer().getDisplayName(), review.getRating(), review.getContent(), review.getCreatedAt());
    }
}
