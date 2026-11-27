package com.moagonggu.backend.inquiry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.OrderInquiry;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.UserStatus;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.OrderInquiryRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class InquiryServiceTests {
    private final GroupBuyOrderRepository orders = mock(GroupBuyOrderRepository.class);
    private final GroupBuyRepository groups = mock(GroupBuyRepository.class);
    private final OrderInquiryRepository inquiries = mock(OrderInquiryRepository.class);
    private final CurrentUserResolver users = mock(CurrentUserResolver.class);
    private final MemberNotificationService notifications = mock(MemberNotificationService.class);
    private final Authentication authentication = mock(Authentication.class);
    private final UUID groupId = UUID.randomUUID();
    private final UUID orderId = UUID.randomUUID();
    private final UUID inquiryId = UUID.randomUUID();
    private final User leader = user("leader@example.test", "공구장");
    private final User participant = user("participant@example.test", "참여자");
    private final User outsider = user("outsider@example.test", "타인");
    private GroupBuy group;
    private GroupBuyOrder order;
    private OrderInquiry inquiry;
    private InquiryService service;

    @BeforeEach
    void setUp() {
        group = new GroupBuy("문의 공구", null, leader, GroupBuyStatus.CLOSED,
            Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600), GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group, "id", groupId);
        order = new GroupBuyOrder(group, participant, OrderStatus.CONFIRMED, BigDecimal.TEN);
        ReflectionTestUtils.setField(order, "id", orderId);
        ReflectionTestUtils.setField(order, "createdAt", Instant.now().minusSeconds(1800));
        inquiry = inquiry("배송은 언제 시작하나요?");
        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        when(inquiries.lockById(inquiryId)).thenReturn(Optional.of(inquiry));
        service = new InquiryService(orders, groups, inquiries, users, notifications);
    }

    @Test
    void participantCanCreateMultipleOrderScopedInquiriesAndHostIsNotifiedOncePerInquiry() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        when(orders.findByIdAndParticipant_Id(orderId, participant.getId())).thenReturn(Optional.of(order));
        when(inquiries.saveAndFlush(any(OrderInquiry.class))).thenAnswer(invocation -> {
            OrderInquiry saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
            ReflectionTestUtils.setField(saved, "createdAt", Instant.now());
            ReflectionTestUtils.setField(saved, "updatedAt", Instant.now());
            return saved;
        });

        var first = service.create(orderId, "첫 문의", authentication);
        var second = service.create(orderId, "두 번째 문의", authentication);

        assertEquals("첫 문의", first.messages().get(0).content());
        assertEquals("두 번째 문의", second.messages().get(0).content());
        verify(notifications).notifyOnce(eq(leader), eq("order-inquiry:new:" + first.id()), any(), any(),
            eq("/mypage/hosted/" + groupId + "/inquiries#inquiry-" + first.id()));
        verify(notifications).notifyOnce(eq(leader), eq("order-inquiry:new:" + second.id()), any(), any(),
            eq("/mypage/hosted/" + groupId + "/inquiries#inquiry-" + second.id()));
    }

    @Test
    void onlyOrderParticipantOrHostCanReadPrivateInquiry() {
        when(inquiries.findByOrder_IdOrderByCreatedAtDesc(orderId)).thenReturn(List.of(inquiry));
        when(users.requireConfigured(authentication)).thenReturn(participant);
        assertEquals(1, service.listForOrder(orderId, authentication).inquiries().size());
        when(users.requireConfigured(authentication)).thenReturn(leader);
        assertEquals(1, service.listForOrder(orderId, authentication).inquiries().size());
        when(users.requireConfigured(authentication)).thenReturn(outsider);
        assertEquals(HttpStatus.NOT_FOUND,
            assertThrows(ResponseStatusException.class, () -> service.listForOrder(orderId, authentication)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND,
            assertThrows(ResponseStatusException.class, () -> service.create(orderId, "타인 문의", authentication)).getStatusCode());
    }

    @Test
    void hostGroupListIncludesUnansweredCountAndOrderInformation() {
        when(users.requireConfigured(authentication)).thenReturn(leader);
        when(inquiries.countByOrder_GroupBuy_IdAndAnsweredAtIsNull(groupId)).thenReturn(1L);
        when(inquiries.findByOrder_GroupBuy_IdOrderByCreatedAtDesc(groupId)).thenReturn(List.of(inquiry));
        var result = service.listForGroup(groupId, authentication);
        assertEquals(1, result.unansweredCount());
        assertEquals(orderId, result.inquiries().get(0).orderId());
        assertEquals("참여자", result.inquiries().get(0).participantNickname());
    }

    @Test
    void onlyGroupLeaderCanListPrivateInquiries() {
        when(users.requireConfigured(authentication)).thenReturn(outsider);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> service.listForGroup(groupId, authentication)).getStatusCode());
        verify(inquiries, never()).findByOrder_GroupBuy_IdOrderByCreatedAtDesc(groupId);
        verify(inquiries, never()).countByOrder_GroupBuy_IdAndAnsweredAtIsNull(groupId);
    }

    @Test
    void onlyHostCanAnswerAndParticipantReceivesADeepLinkNotification() {
        when(users.requireConfigured(authentication)).thenReturn(participant);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> service.answer(orderId, inquiryId, "참여자 답변", authentication)).getStatusCode());

        when(users.requireConfigured(authentication)).thenReturn(leader);
        var result = service.answer(orderId, inquiryId, "내일 발송합니다.", authentication);
        assertEquals(InquiryService.InquiryStatus.ANSWERED, result.status());
        assertEquals(2, result.messages().size());
        verify(notifications).notifyOnce(eq(participant), eq("order-inquiry:answered:" + inquiryId), any(), any(),
            eq("/mypage/orders/" + orderId + "#inquiry-" + inquiryId));

        OrderInquiry another = inquiry("다른 문의");
        ReflectionTestUtils.setField(another, "id", UUID.randomUUID());
        when(inquiries.lockById(another.getId())).thenReturn(Optional.of(another));
        when(users.requireConfigured(authentication)).thenReturn(outsider);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> service.answer(orderId, another.getId(), "침입 답변", authentication)).getStatusCode());
        when(users.requireConfigured(authentication)).thenReturn(leader);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> service.answer(UUID.randomUUID(), another.getId(), "잘못된 주문 경로", authentication)).getStatusCode());
        verify(inquiries, never()).save(any());
    }

    @Test
    void answeredInquiryCannotBeAnsweredAgain() {
        inquiry.answer(leader, "이미 등록된 답변", Instant.now());
        when(users.requireConfigured(authentication)).thenReturn(leader);

        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> service.answer(orderId, inquiryId, "중복 답변", authentication)).getStatusCode());
        verify(notifications, never()).notifyOnce(any(), any(), any(), any(), any());
    }

    private OrderInquiry inquiry(String content) {
        OrderInquiry value = new OrderInquiry(order, content);
        ReflectionTestUtils.setField(value, "id", inquiryId);
        ReflectionTestUtils.setField(value, "createdAt", Instant.now().minusSeconds(60));
        ReflectionTestUtils.setField(value, "updatedAt", Instant.now().minusSeconds(60));
        return value;
    }

    private static User user(String email, String name) {
        User user = new User(email, name, null, UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }
}
