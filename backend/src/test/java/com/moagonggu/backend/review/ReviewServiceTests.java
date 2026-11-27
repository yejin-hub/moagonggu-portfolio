package com.moagonggu.backend.review;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.TransactionReview;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.ReviewDirection;
import com.moagonggu.backend.domain.enums.ShipmentStatus;
import com.moagonggu.backend.domain.enums.UserStatus;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.RefundRequestRepository;
import com.moagonggu.backend.repository.ShipmentRepository;
import com.moagonggu.backend.repository.TransactionReviewRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class ReviewServiceTests {
    private final GroupBuyOrderRepository orders = mock(GroupBuyOrderRepository.class);
    private final ShipmentRepository shipments = mock(ShipmentRepository.class);
    private final RefundRequestRepository refunds = mock(RefundRequestRepository.class);
    private final TransactionReviewRepository reviews = mock(TransactionReviewRepository.class);
    private final CurrentUserResolver users = mock(CurrentUserResolver.class);
    private final MemberNotificationService notifications = mock(MemberNotificationService.class);
    private final Authentication authentication = mock(Authentication.class);
    private final UUID orderId = UUID.randomUUID();
    private final User leader = user("leader@example.test", "공구장");
    private final User participant = user("participant@example.test", "참여자");
    private final List<TransactionReview> stored = new ArrayList<>();
    private GroupBuyOrder order;
    private Shipment shipment;
    private ReviewService service;

    @BeforeEach
    void setUp() {
        GroupBuy group = new GroupBuy("공구", null, leader, GroupBuyStatus.CLOSED,
            Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600), GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group, "id", UUID.randomUUID());
        order = new GroupBuyOrder(group, participant, OrderStatus.COMPLETED, BigDecimal.TEN);
        ReflectionTestUtils.setField(order, "id", orderId);
        shipment = new Shipment(order, ShipmentStatus.DELIVERED);
        ReflectionTestUtils.setField(shipment, "deliveredAt", Instant.now().minusSeconds(3600));
        shipment.confirmReceipt(Instant.now().minusSeconds(1800));
        when(users.requireConfigured(authentication)).thenReturn(participant);
        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        when(orders.lockById(orderId)).thenReturn(Optional.of(order));
        when(shipments.findByOrder_Id(orderId)).thenReturn(Optional.of(shipment));
        when(refunds.existsByOrder_IdAndStatusIn(eq(orderId), anyList())).thenReturn(false);
        when(reviews.findByOrder_IdOrderByCreatedAtAsc(orderId)).thenAnswer(ignored -> List.copyOf(stored));
        when(reviews.existsByOrder_IdAndDirection(eq(orderId), any())).thenAnswer(invocation -> {
            ReviewDirection direction = invocation.getArgument(1);
            return stored.stream().anyMatch(review -> review.getDirection() == direction);
        });
        when(reviews.saveAndFlush(any(TransactionReview.class))).thenAnswer(invocation -> {
            TransactionReview review = invocation.getArgument(0);
            ReflectionTestUtils.setField(review, "id", UUID.randomUUID());
            ReflectionTestUtils.setField(review, "createdAt", Instant.now());
            stored.add(review);
            return review;
        });
        service = new ReviewService(orders, shipments, refunds, reviews, users, notifications);
    }

    @Test
    void onlyCompletedNonRefundedTransactionsAreEligible() {
        ReflectionTestUtils.setField(shipment, "status", ShipmentStatus.SHIPPED);
        ReflectionTestUtils.setField(shipment, "deliveredAt", null);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.status(orderId, authentication)).getStatusCode());

        ReflectionTestUtils.setField(order, "status", OrderStatus.CANCELLED);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.submit(orderId, 5, null, authentication)).getStatusCode());

        ReflectionTestUtils.setField(order, "status", OrderStatus.CONFIRMED);
        ReflectionTestUtils.setField(shipment, "status", ShipmentStatus.DELIVERED);
        ReflectionTestUtils.setField(shipment, "deliveredAt", Instant.now().minusSeconds(60));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.status(orderId, authentication)).getStatusCode());

        ReflectionTestUtils.setField(order, "status", OrderStatus.COMPLETED);
        when(refunds.existsByOrder_IdAndStatusIn(eq(orderId), anyList())).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.status(orderId, authentication)).getStatusCode());
        verify(reviews, never()).findByOrder_IdOrderByCreatedAtAsc(orderId);
    }

    @Test
    void bothSidesCanReadAndSubmitOnlyAfterTheIndividualTransactionCompletes() {
        for (User viewer : List.of(participant, leader)) {
            when(users.requireConfigured(authentication)).thenReturn(viewer);
            ReflectionTestUtils.setField(order, "status", OrderStatus.CONFIRMED);
            assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.status(orderId, authentication)).getStatusCode());
            assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.submit(orderId, 5, null, authentication)).getStatusCode());

            ReflectionTestUtils.setField(order, "status", OrderStatus.COMPLETED);
            assertTrue(service.status(orderId, authentication).canSubmit());
            assertTrue(service.submit(orderId, 5, null, authentication).submitted());
        }
        assertEquals(2, stored.size());
    }

    @Test
    void receiptConfirmationIsRequiredForBothReviewDirectionsAndDirectApiCalls() {
        ReflectionTestUtils.setField(shipment, "receiptConfirmedAt", null);
        for (User viewer : List.of(participant, leader)) {
            when(users.requireConfigured(authentication)).thenReturn(viewer);
            assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.status(orderId, authentication)).getStatusCode());
            assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.submit(orderId, 5, null, authentication)).getStatusCode());
        }
        verify(reviews, org.mockito.Mockito.times(2)).findByOrder_IdOrderByCreatedAtAsc(orderId);
        verify(reviews, never()).saveAndFlush(any(TransactionReview.class));

        shipment.confirmReceipt(Instant.now());
        when(users.requireConfigured(authentication)).thenReturn(participant);
        assertTrue(service.status(orderId, authentication).canSubmit());
        assertTrue(service.submit(orderId, 5, null, authentication).submitted());
    }

    @Test
    void existingReviewsRemainVisibleWithoutReceiptConfirmation() {
        stored.add(review(leader, participant, ReviewDirection.LEADER_TO_PARTICIPANT, 4,
            shipment.getDeliveredAt()));
        stored.add(review(participant, leader, ReviewDirection.PARTICIPANT_TO_LEADER, 5,
            shipment.getDeliveredAt()));
        ReflectionTestUtils.setField(shipment, "receiptConfirmedAt", null);

        var historical = service.status(orderId, authentication);
        assertEquals(ReviewService.ReviewState.PUBLISHED, historical.state());
        assertEquals(2, historical.publishedReviews().size());
        assertFalse(historical.canSubmit());
        assertEquals(2, stored.size());

        shipment.confirmReceipt(Instant.now());
        var result = service.status(orderId, authentication);
        assertEquals(ReviewService.ReviewState.PUBLISHED, result.state());
        assertEquals(2, result.publishedReviews().size());
        assertFalse(result.canSubmit());
    }

    @Test
    void anotherMemberCannotReadOrWriteTheOrderReview() {
        when(users.requireConfigured(authentication)).thenReturn(user("stranger@example.test", "타인"));
        ResponseStatusException read = assertThrows(ResponseStatusException.class,
            () -> service.status(orderId, authentication));
        ResponseStatusException write = assertThrows(ResponseStatusException.class,
            () -> service.submit(orderId, 5, null, authentication));
        assertEquals(HttpStatus.NOT_FOUND, read.getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, write.getStatusCode());
    }

    @Test
    void oneReviewRemainsBlindAndDuplicateSubmissionIsBlocked() {
        ReviewService.ReviewStatus result = service.submit(orderId, 5, "좋았어요", authentication);
        assertEquals(ReviewService.ReviewState.WAITING_FOR_OTHER, result.state());
        assertTrue(result.submitted());
        assertFalse(result.canSubmit());
        assertTrue(result.publishedReviews().isEmpty());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.submit(orderId, 4, "중복", authentication)).getStatusCode());
        verify(orders, org.mockito.Mockito.atLeastOnce()).lockById(orderId);
    }

    @Test
    void secondReviewImmediatelyPublishesBoth() {
        stored.add(review(leader, participant, ReviewDirection.LEADER_TO_PARTICIPANT, 4,
            Instant.now().minusSeconds(120)));
        ReviewService.ReviewStatus result = service.submit(orderId, 5, "좋았어요", authentication);
        assertEquals(ReviewService.ReviewState.PUBLISHED, result.state());
        assertEquals(2, result.publishedReviews().size());
        verify(notifications).notifyOnce(eq(participant), eq("review-published:" + orderId + ":participant"),
            any(), any(), eq("/mypage/orders/" + orderId));
    }

    @Test
    void leaderWritesTheOppositeDirectionForTheSameIndividualOrder() {
        when(users.requireConfigured(authentication)).thenReturn(leader);
        ReviewService.ReviewStatus result = service.submit(orderId, 4, null, authentication);
        assertEquals(ReviewDirection.LEADER_TO_PARTICIPANT, result.myDirection());
        assertEquals(ReviewDirection.LEADER_TO_PARTICIPANT, stored.get(0).getDirection());
        assertEquals(participant.getId(), stored.get(0).getReviewee().getId());
    }

    @Test
    void deadlinePublishesSubmittedReviewAndBlocksNewReview() {
        Instant completed = Instant.now().minusSeconds(15L * 24 * 3600);
        ReflectionTestUtils.setField(shipment, "deliveredAt", completed);
        ReflectionTestUtils.setField(shipment, "receiptConfirmedAt", completed.plusSeconds(60));
        stored.add(review(leader, participant, ReviewDirection.LEADER_TO_PARTICIPANT, 3,
            completed.plusSeconds(60)));

        ReviewService.ReviewStatus result = service.status(orderId, authentication);
        assertEquals(ReviewService.ReviewState.PUBLISHED, result.state());
        assertEquals(1, result.publishedReviews().size());
        assertFalse(result.canSubmit());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.submit(orderId, 5, null, authentication)).getStatusCode());
    }

    @Test
    void lateReceiptConfirmationStartsANewFourteenDayWindow() {
        Instant now = Instant.parse("2026-11-02T00:00:00Z");
        Instant receipt = now.minus(1, ChronoUnit.HOURS);
        ReflectionTestUtils.setField(service, "clock", Clock.fixed(now, ZoneOffset.UTC));
        ReflectionTestUtils.setField(shipment, "deliveredAt", now.minus(30, ChronoUnit.DAYS));
        ReflectionTestUtils.setField(shipment, "receiptConfirmedAt", receipt);

        var before = service.status(orderId, authentication);
        assertTrue(before.canSubmit());
        assertEquals(receipt.plus(14, ChronoUnit.DAYS), before.submissionDeadlineAt());
        assertEquals(shipment.getDeliveredAt(), before.transactionCompletedAt());

        var submitted = service.submit(orderId, 5, null, authentication);
        assertTrue(submitted.submitted());
        assertEquals(receipt.plus(14, ChronoUnit.DAYS), stored.get(0).getSubmissionDeadlineAt());
    }

    @Test
    void exactReceiptDeadlineIsExclusiveForBothReviewDirections() {
        Instant deadline = Instant.parse("2026-11-02T00:00:00Z");
        Instant receipt = deadline.minus(14, ChronoUnit.DAYS);
        ReflectionTestUtils.setField(shipment, "deliveredAt", receipt.minus(1, ChronoUnit.DAYS));
        ReflectionTestUtils.setField(shipment, "receiptConfirmedAt", receipt);
        ReflectionTestUtils.setField(service, "clock", Clock.fixed(deadline.minusNanos(1), ZoneOffset.UTC));

        assertTrue(service.status(orderId, authentication).canSubmit());
        assertTrue(service.submit(orderId, 5, null, authentication).submitted());

        when(users.requireConfigured(authentication)).thenReturn(leader);
        ReflectionTestUtils.setField(service, "clock", Clock.fixed(deadline, ZoneOffset.UTC));
        assertFalse(service.status(orderId, authentication).canSubmit());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.submit(orderId, 4, null, authentication)).getStatusCode());

        ReflectionTestUtils.setField(service, "clock", Clock.fixed(deadline.plusNanos(1), ZoneOffset.UTC));
        assertFalse(service.status(orderId, authentication).canSubmit());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.submit(orderId, 4, null, authentication)).getStatusCode());
    }

    @Test
    void refundAndStrangerStillCannotReadHistoricalReviews() {
        stored.add(review(leader, participant, ReviewDirection.LEADER_TO_PARTICIPANT, 4,
            shipment.getDeliveredAt()));
        ReflectionTestUtils.setField(shipment, "receiptConfirmedAt", null);
        when(refunds.existsByOrder_IdAndStatusIn(eq(orderId), anyList())).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.status(orderId, authentication)).getStatusCode());
        verify(reviews, never()).findByOrder_IdOrderByCreatedAtAsc(orderId);

        when(refunds.existsByOrder_IdAndStatusIn(eq(orderId), anyList())).thenReturn(false);
        when(users.requireConfigured(authentication)).thenReturn(user("stranger@example.test", "타인"));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> service.status(orderId, authentication)).getStatusCode());
        verify(reviews, never()).findByOrder_IdOrderByCreatedAtAsc(orderId);
    }

    private TransactionReview review(User reviewer, User reviewee, ReviewDirection direction, int rating,
            Instant completedAt) {
        TransactionReview review = new TransactionReview(order, reviewer, reviewee, direction, rating, null, completedAt);
        ReflectionTestUtils.setField(review, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(review, "createdAt", completedAt.plusSeconds(30));
        return review;
    }

    private static User user(String email, String name) {
        User user = new User(email, name, null, UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }
}
