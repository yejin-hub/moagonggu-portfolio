package com.moagonggu.backend.review;

import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.RefundRequest;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.TransactionReview;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.ReviewDirection;
import com.moagonggu.backend.domain.enums.ShipmentStatus;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.RefundRequestRepository;
import com.moagonggu.backend.repository.ShipmentRepository;
import com.moagonggu.backend.repository.TransactionReviewRepository;
import java.time.Instant;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReviewService {
    public enum ReviewState { NOT_ELIGIBLE, AVAILABLE, WAITING_FOR_OTHER, PUBLISHED, DEADLINE_EXPIRED }
    public record PublishedReview(UUID id, ReviewDirection direction, String authorNickname, int rating,
        String content, Instant createdAt) {}
    public record ReviewStatus(UUID orderId, ReviewDirection myDirection, ReviewState state,
        boolean submitted, boolean canSubmit, Instant transactionCompletedAt, Instant submissionDeadlineAt,
        List<PublishedReview> publishedReviews) {}

    private static final List<RefundRequest.Status> DISQUALIFYING_REFUNDS =
        List.of(RefundRequest.Status.REQUESTED, RefundRequest.Status.REVIEWING, RefundRequest.Status.COMPLETED);

    private final GroupBuyOrderRepository orders;
    private final ShipmentRepository shipments;
    private final RefundRequestRepository refunds;
    private final TransactionReviewRepository reviews;
    private final CurrentUserResolver users;
    private final MemberNotificationService notifications;
    private Clock clock = Clock.systemUTC();

    private record Eligibility(Instant completedAt, Instant receiptConfirmedAt) {}

    public ReviewService(GroupBuyOrderRepository orders, ShipmentRepository shipments,
            RefundRequestRepository refunds, TransactionReviewRepository reviews, CurrentUserResolver users,
            MemberNotificationService notifications) {
        this.orders = orders;
        this.shipments = shipments;
        this.refunds = refunds;
        this.reviews = reviews;
        this.users = users;
        this.notifications = notifications;
    }

    @Transactional
    public ReviewStatus status(UUID orderId, Authentication authentication) {
        User viewer = users.requireConfigured(authentication);
        GroupBuyOrder order = authorizedOrder(orderId, viewer, false);
        ReviewDirection direction = directionFor(order, viewer);
        Eligibility eligibility = eligibility(order);
        if (eligibility == null) throw conflict("완료된 개별 거래만 리뷰를 조회할 수 있습니다.");
        List<TransactionReview> orderReviews = reviews.findByOrder_IdOrderByCreatedAtAsc(orderId);
        if (eligibility.receiptConfirmedAt() == null && orderReviews.isEmpty()) {
            throw conflict("수령 확인 후 리뷰를 조회할 수 있습니다.");
        }
        if (eligibility.receiptConfirmedAt() != null) notifyAvailable(order);
        Instant deadline = eligibility.receiptConfirmedAt() == null
            ? orderReviews.get(0).getSubmissionDeadlineAt()
            : eligibility.receiptConfirmedAt().plus(14, ChronoUnit.DAYS);
        return buildStatus(order, direction, eligibility.completedAt(), deadline,
            Instant.now(clock), eligibility.receiptConfirmedAt() != null, orderReviews, true);
    }

    @Transactional
    public ReviewStatus submit(UUID orderId, int rating, String content, Authentication authentication) {
        User reviewer = users.requireConfigured(authentication);
        GroupBuyOrder order = authorizedOrder(orderId, reviewer, true);
        ReviewDirection direction = directionFor(order, reviewer);
        Eligibility eligibility = eligibility(order);
        if (eligibility == null) throw conflict("완료된 개별 거래만 리뷰를 작성할 수 있습니다.");
        if (eligibility.receiptConfirmedAt() == null) throw conflict("수령 확인 후 리뷰를 작성할 수 있습니다.");
        Instant now = Instant.now(clock);
        Instant deadline = eligibility.receiptConfirmedAt().plus(14, ChronoUnit.DAYS);
        if (!now.isBefore(deadline)) throw conflict("리뷰 작성 기한이 종료되었습니다.");
        if (reviews.existsByOrder_IdAndDirection(orderId, direction)) {
            throw conflict("이 거래에 대한 리뷰를 이미 작성했습니다.");
        }
        String cleanContent = content == null || content.isBlank() ? null : content.strip();
        User reviewee = direction == ReviewDirection.PARTICIPANT_TO_LEADER
            ? order.getGroupBuy().getLeader() : order.getParticipant();
        reviews.saveAndFlush(new TransactionReview(order, reviewer, reviewee, direction, rating,
            cleanContent, eligibility.receiptConfirmedAt()));
        ReviewStatus result = buildStatus(order, direction, eligibility.completedAt(), deadline, now,
            true, reviews.findByOrder_IdOrderByCreatedAtAsc(orderId), true);
        if (result.state() == ReviewState.PUBLISHED) notifyPublished(order);
        return result;
    }

    private ReviewStatus buildStatus(GroupBuyOrder order, ReviewDirection myDirection, Instant completedAt,
            Instant deadline, Instant now, boolean canWrite, List<TransactionReview> orderReviews,
            boolean sendExpiryNotification) {
        boolean submitted = orderReviews.stream().anyMatch(review -> review.getDirection() == myDirection);
        boolean deadlinePassed = !now.isBefore(deadline);
        boolean published = orderReviews.size() == 2 || deadlinePassed && !orderReviews.isEmpty();
        ReviewState state = published ? ReviewState.PUBLISHED
            : deadlinePassed ? ReviewState.DEADLINE_EXPIRED
            : submitted ? ReviewState.WAITING_FOR_OTHER
            : canWrite ? ReviewState.AVAILABLE : ReviewState.NOT_ELIGIBLE;
        if (published && deadlinePassed && sendExpiryNotification) notifyPublished(order);
        List<PublishedReview> visible = published ? orderReviews.stream().map(ReviewService::published).toList() : List.of();
        return new ReviewStatus(order.getId(), myDirection, state, submitted,
            canWrite && !submitted && !deadlinePassed, completedAt, deadline, visible);
    }

    private GroupBuyOrder authorizedOrder(UUID orderId, User viewer, boolean lock) {
        GroupBuyOrder order = (lock ? orders.lockById(orderId) : orders.findById(orderId))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."));
        UUID viewerId = viewer.getId();
        if (!viewerId.equals(order.getParticipant().getId())
            && !viewerId.equals(order.getGroupBuy().getLeader().getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다.");
        }
        return order;
    }

    private ReviewDirection directionFor(GroupBuyOrder order, User reviewer) {
        return reviewer.getId().equals(order.getParticipant().getId())
            ? ReviewDirection.PARTICIPANT_TO_LEADER : ReviewDirection.LEADER_TO_PARTICIPANT;
    }

    private Eligibility eligibility(GroupBuyOrder order) {
        if (order.getStatus() != OrderStatus.COMPLETED) return null;
        if (refunds.existsByOrder_IdAndStatusIn(order.getId(), DISQUALIFYING_REFUNDS)) return null;
        Shipment shipment = shipments.findByOrder_Id(order.getId()).orElse(null);
        if (shipment != null && shipment.getStatus() == ShipmentStatus.DELIVERED
            && shipment.getDeliveredAt() != null)
            return new Eligibility(shipment.getDeliveredAt(), shipment.getReceiptConfirmedAt());
        return null;
    }

    private void notifyAvailable(GroupBuyOrder order) {
        notifications.notifyOnce(order.getParticipant(), "review-available:" + order.getId() + ":participant",
            "수령 확인이 완료되어 리뷰를 작성할 수 있어요", "수령 확인 시각부터 14일 안에 공구장 리뷰를 남겨 주세요.",
            "/mypage/orders/" + order.getId());
        notifications.notifyOnce(order.getGroupBuy().getLeader(), "review-available:" + order.getId() + ":leader",
            "수령 확인이 완료되어 리뷰를 작성할 수 있어요", "참여자의 수령 확인 시각부터 14일 안에 참여자 리뷰를 남겨 주세요.",
            leaderOrderPath(order));
    }

    private void notifyPublished(GroupBuyOrder order) {
        notifications.notifyOnce(order.getParticipant(), "review-published:" + order.getId() + ":participant",
            "상호 리뷰가 공개되었어요", "상대방과 작성한 리뷰를 주문 상세에서 확인할 수 있어요.",
            "/mypage/orders/" + order.getId());
        notifications.notifyOnce(order.getGroupBuy().getLeader(), "review-published:" + order.getId() + ":leader",
            "상호 리뷰가 공개되었어요", "상대방과 작성한 리뷰를 주문 상세에서 확인할 수 있어요.",
            leaderOrderPath(order));
    }

    private static String leaderOrderPath(GroupBuyOrder order) {
        return "/mypage/hosted/" + order.getGroupBuy().getId() + "/orders/" + order.getId();
    }

    private static PublishedReview published(TransactionReview review) {
        return new PublishedReview(review.getId(), review.getDirection(), review.getReviewer().getDisplayName(),
            review.getRating(), review.getContent(), review.getCreatedAt());
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
