package com.moagonggu.backend.announcement;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyAnnouncement;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyAnnouncementRepository;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class AnnouncementService {
    public record AnnouncementView(UUID id, String title, String content, Instant createdAt, Instant updatedAt) {}
    public record AnnouncementList(boolean canManage, List<AnnouncementView> announcements) {}

    private final GroupBuyRepository groups;
    private final GroupBuyOrderRepository orders;
    private final GroupBuyAnnouncementRepository announcements;
    private final CurrentUserResolver users;
    private final MemberNotificationService notifications;

    public AnnouncementService(GroupBuyRepository groups, GroupBuyOrderRepository orders,
            GroupBuyAnnouncementRepository announcements, CurrentUserResolver users,
            MemberNotificationService notifications) {
        this.groups = groups;
        this.orders = orders;
        this.announcements = announcements;
        this.users = users;
        this.notifications = notifications;
    }

    public AnnouncementList list(UUID groupId, Authentication authentication) {
        User viewer = users.requireConfigured(authentication);
        GroupBuy group = requiredGroup(groupId);
        boolean leader = group.getLeader().getId().equals(viewer.getId());
        boolean participant = !leader && orders.findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(
            groupId, viewer.getId(), OrderStatus.CANCELLED)
            .filter(order -> order.getStatus() != OrderStatus.PENDING
                || order.getPaymentDeadline() != null && Instant.now().isBefore(order.getPaymentDeadline()))
            .isPresent();
        if (!leader && !participant) throw forbidden();
        return new AnnouncementList(leader, announcements.findByGroupBuy_IdOrderByCreatedAtDesc(groupId)
            .stream().map(AnnouncementService::view).toList());
    }

    @Transactional
    public AnnouncementView create(UUID groupId, String title, String content, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        GroupBuy group = groups.lockActiveById(groupId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구를 찾을 수 없습니다."));
        requireLeader(group, leader);
        GroupBuyAnnouncement saved = announcements.saveAndFlush(
            new GroupBuyAnnouncement(group, leader, title, content));
        for (User participant : orders.findDistinctParticipantsForAnnouncements(groupId)) {
            notifications.notifyOnce(participant,
                "group-announcement:" + saved.getId() + ":" + participant.getId(),
                "새 공구 공지가 등록되었어요", saved.getTitle(),
                "/group-buys/" + groupId + "#announcement-" + saved.getId());
        }
        return view(saved);
    }

    @Transactional
    public AnnouncementView update(UUID groupId, UUID announcementId, String title, String content,
            Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        GroupBuyAnnouncement announcement = requiredAnnouncement(groupId, announcementId);
        requireLeader(announcement.getGroupBuy(), leader);
        announcement.update(title, content);
        announcements.flush();
        return view(announcement);
    }

    @Transactional
    public void delete(UUID groupId, UUID announcementId, Authentication authentication) {
        User leader = users.requireConfigured(authentication);
        GroupBuyAnnouncement announcement = requiredAnnouncement(groupId, announcementId);
        requireLeader(announcement.getGroupBuy(), leader);
        announcements.delete(announcement);
    }

    private GroupBuy requiredGroup(UUID groupId) {
        return groups.findByIdAndDeletedAtIsNull(groupId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구를 찾을 수 없습니다."));
    }

    private GroupBuyAnnouncement requiredAnnouncement(UUID groupId, UUID announcementId) {
        return announcements.findByIdAndGroupBuy_Id(announcementId, groupId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공지를 찾을 수 없습니다."));
    }

    private static void requireLeader(GroupBuy group, User user) {
        if (!group.getLeader().getId().equals(user.getId())) throw forbidden();
    }

    private static ResponseStatusException forbidden() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "이 공구의 공지 권한이 없습니다.");
    }

    private static AnnouncementView view(GroupBuyAnnouncement announcement) {
        return new AnnouncementView(announcement.getId(), announcement.getTitle(), announcement.getContent(),
            announcement.getCreatedAt(), announcement.getUpdatedAt());
    }
}
