package com.moagonggu.backend.review;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.TransactionReview;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.ReviewDirection;
import com.moagonggu.backend.domain.enums.UserStatus;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.TransactionReviewRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class TrustServiceTests {
    private final GroupBuyOrderRepository orders = mock(GroupBuyOrderRepository.class);
    private final TransactionReviewRepository reviews = mock(TransactionReviewRepository.class);
    private final UUID leaderId = UUID.randomUUID();
    private TrustService service;

    @BeforeEach
    void setUp() {
        service = new TrustService(orders, reviews);
        when(reviews.findPublishedForReviewee(org.mockito.ArgumentMatchers.eq(leaderId),
            org.mockito.ArgumentMatchers.any())).thenReturn(List.of());
    }

    @Test
    void zeroThroughFourCompletedTradesNeverReceiveAnInventedScore() {
        for (long completed = 0; completed < TrustService.MIN_COMPLETED_TRADES; completed++) {
            when(orders.countCompletedTradesForLeader(leaderId)).thenReturn(completed);
            when(orders.countDeliveredTradesForLeader(leaderId)).thenReturn(completed);
            TrustService.TrustSummary result = service.forProfile(leaderId);
            assertFalse(result.trustDataSufficient());
            assertNull(result.trustScore());
            assertEquals(completed, result.completedTransactionCount());
        }
    }

    @Test
    void fiveOrMoreTradesUseDistinctFulfillmentEvidenceAndOnlyPublishedParticipantReviews() {
        when(orders.countCompletedTradesForLeader(leaderId)).thenReturn(5L);
        when(orders.countDeliveredTradesForLeader(leaderId)).thenReturn(4L);
        when(reviews.findPublishedForReviewee(org.mockito.ArgumentMatchers.eq(leaderId),
            org.mockito.ArgumentMatchers.any())).thenReturn(List.of(review(4), review(4)));

        TrustService.TrustSummary result = service.forProfile(leaderId);

        assertTrue(result.trustDataSufficient());
        assertEquals(78.5, result.trustScore());
        assertEquals(4.0, result.averageReviewRating());
        assertEquals(2, result.publicReviewCount());
        verify(orders).countCompletedTradesForLeader(leaderId);
        verify(orders).countDeliveredTradesForLeader(leaderId);
    }

    @Test
    void noPublicReviewUsesOnlyObservedFulfillmentInsteadOfAPlaceholderRating() {
        when(orders.countCompletedTradesForLeader(leaderId)).thenReturn(5L);
        when(orders.countDeliveredTradesForLeader(leaderId)).thenReturn(5L);
        TrustService.TrustSummary result = service.forProfile(leaderId);
        assertEquals(100.0, result.trustScore());
        assertNull(result.averageReviewRating());
        assertEquals(0, result.publicReviewCount());
    }

    private TransactionReview review(int rating) {
        User leader = user("leader@example.test", "공구장", leaderId);
        User participant = user(UUID.randomUUID() + "@example.test", "참여자", UUID.randomUUID());
        GroupBuy group = new GroupBuy("완료 공구", null, leader, GroupBuyStatus.CLOSED,
            Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600), GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group, "id", UUID.randomUUID());
        GroupBuyOrder order = new GroupBuyOrder(group, participant, OrderStatus.CONFIRMED, BigDecimal.TEN);
        ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
        TransactionReview review = new TransactionReview(order, participant, leader,
            ReviewDirection.PARTICIPANT_TO_LEADER, rating, "공개 리뷰", Instant.now().minusSeconds(3600));
        ReflectionTestUtils.setField(review, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(review, "createdAt", Instant.now().minusSeconds(1800));
        return review;
    }

    private static User user(String email, String name, UUID id) {
        User user = new User(email, name, null, UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
