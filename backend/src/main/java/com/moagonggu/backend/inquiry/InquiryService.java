package com.moagonggu.backend.inquiry;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.OrderInquiry;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.OrderInquiryRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class InquiryService {
    public enum InquiryStatus { WAITING, ANSWERED }
    public enum AuthorRole { PARTICIPANT, HOST }
    public record InquiryMessage(AuthorRole authorRole, String authorName, String content, Instant createdAt) {}
    public record InquiryView(UUID id, UUID orderId, UUID groupBuyId, String groupBuyTitle,
        OrderStatus orderStatus, String participantNickname, BigDecimal orderTotalAmount,
        InquiryStatus status, Instant createdAt, List<InquiryMessage> messages) {}
    public record OrderInquiryList(boolean canAsk, boolean canAnswer, List<InquiryView> inquiries) {}
    public record GroupInquiryList(long unansweredCount, List<InquiryView> inquiries) {}

    private final GroupBuyOrderRepository orders;
    private final GroupBuyRepository groups;
    private final OrderInquiryRepository inquiries;
    private final CurrentUserResolver users;
    private final MemberNotificationService notifications;

    public InquiryService(GroupBuyOrderRepository orders, GroupBuyRepository groups,
            OrderInquiryRepository inquiries, CurrentUserResolver users,
            MemberNotificationService notifications) {
        this.orders = orders;
        this.groups = groups;
        this.inquiries = inquiries;
        this.users = users;
        this.notifications = notifications;
    }

    public OrderInquiryList listForOrder(UUID orderId, Authentication authentication) {
        User viewer = users.requireConfigured(authentication);
        GroupBuyOrder order = requiredOrder(orderId);
        boolean participant = order.getParticipant().getId().equals(viewer.getId());
        boolean leader = order.getGroupBuy().getLeader().getId().equals(viewer.getId());
        if (!participant && !leader) throw notFound();
        return new OrderInquiryList(participant, leader,
            inquiries.findByOrder_IdOrderByCreatedAtDesc(orderId).stream().map(InquiryService::view).toList());
    }

    public GroupInquiryList listForGroup(UUID groupId, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        GroupBuy group = groups.findByIdAndDeletedAtIsNull(groupId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구를 찾을 수 없습니다."));
        requireLeader(group, leader);
        return new GroupInquiryList(inquiries.countByOrder_GroupBuy_IdAndAnsweredAtIsNull(groupId),
            inquiries.findByOrder_GroupBuy_IdOrderByCreatedAtDesc(groupId).stream()
                .map(InquiryService::view).toList());
    }

    @Transactional
    public InquiryView create(UUID orderId, String content, Authentication authentication) {
        User participant = users.requireConfigured(authentication);
        GroupBuyOrder order = orders.findByIdAndParticipant_Id(orderId, participant.getId())
            .orElseThrow(InquiryService::notFound);
        OrderInquiry saved = inquiries.saveAndFlush(new OrderInquiry(order, content));
        notifications.notifyOnce(order.getGroupBuy().getLeader(), "order-inquiry:new:" + saved.getId(),
            "새 1:1 문의가 도착했어요", order.getParticipant().getDisplayName() + "님의 주문 문의를 확인해 주세요.",
            "/mypage/hosted/" + order.getGroupBuy().getId() + "/inquiries#inquiry-" + saved.getId());
        return view(saved);
    }

    @Transactional
    public InquiryView answer(UUID orderId, UUID inquiryId, String content, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        OrderInquiry inquiry = inquiries.lockById(inquiryId).orElseThrow(InquiryService::notFound);
        if (!inquiry.getOrder().getId().equals(orderId)) throw notFound();
        requireLeader(inquiry.getOrder().getGroupBuy(), leader);
        if (inquiry.getAnsweredAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 답변한 문의입니다.");
        }
        inquiry.answer(leader, content, Instant.now());
        inquiries.flush();
        notifications.notifyOnce(inquiry.getOrder().getParticipant(), "order-inquiry:answered:" + inquiryId,
            "1:1 문의에 답변이 등록되었어요", inquiry.getOrder().getGroupBuy().getTitle() + " 주문 문의 답변을 확인해 주세요.",
            "/mypage/orders/" + orderId + "#inquiry-" + inquiryId);
        return view(inquiry);
    }

    private GroupBuyOrder requiredOrder(UUID orderId) {
        return orders.findById(orderId).orElseThrow(InquiryService::notFound);
    }

    private static void requireLeader(GroupBuy group, User user) {
        if (!group.getLeader().getId().equals(user.getId())) throw notFound();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "주문 문의를 찾을 수 없습니다.");
    }

    private static InquiryView view(OrderInquiry inquiry) {
        GroupBuyOrder order = inquiry.getOrder();
        List<InquiryMessage> messages = new ArrayList<>();
        messages.add(new InquiryMessage(AuthorRole.PARTICIPANT, order.getParticipant().getDisplayName(),
            inquiry.getQuestionContent(), inquiry.getCreatedAt()));
        if (inquiry.getAnsweredAt() != null) {
            messages.add(new InquiryMessage(AuthorRole.HOST, inquiry.getAnsweredBy().getDisplayName(),
                inquiry.getAnswerContent(), inquiry.getAnsweredAt()));
        }
        return new InquiryView(inquiry.getId(), order.getId(), order.getGroupBuy().getId(),
            order.getGroupBuy().getTitle(), order.getStatus(), order.getParticipant().getDisplayName(),
            order.getTotalAmount(), inquiry.getAnsweredAt() == null ? InquiryStatus.WAITING : InquiryStatus.ANSWERED,
            inquiry.getCreatedAt(), List.copyOf(messages));
    }
}
