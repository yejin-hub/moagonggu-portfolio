package com.moagonggu.backend.notification;

import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.repository.GroupBuyFavoriteRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.ProductRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class GroupDeadlineReminderService {
    private final GroupBuyRepository groups;
    private final ProductRepository products;
    private final GroupBuyFavoriteRepository favorites;
    private final MemberNotificationService notifications;

    public GroupDeadlineReminderService(GroupBuyRepository groups, ProductRepository products,
            GroupBuyFavoriteRepository favorites, MemberNotificationService notifications) {
        this.groups = groups; this.products = products; this.favorites = favorites; this.notifications = notifications;
    }

    public void notifyFavorites(UUID groupId) {
        var group = groups.findByIdAndDeletedAtIsNull(groupId).orElse(null);
        Instant now = Instant.now();
        if (group == null || group.getStatus() != GroupBuyStatus.RECRUITING
            || group.getRecruitmentStartsAt().isAfter(now) || !group.getRecruitmentEndsAt().isAfter(now)
            || Duration.between(now, group.getRecruitmentEndsAt()).compareTo(Duration.ofHours(24)) > 0
            || !products.existsAvailableByGroupBuyId(groupId)) return;
        String deadlineKey = group.getRecruitmentEndsAt().toEpochMilli() + "";
        for (var favorite : favorites.findByGroupBuy_Id(groupId)) {
            try {
                notifications.notifyOnce(favorite.getUser(),
                    "group-deadline:" + groupId + ":" + deadlineKey + ":" + favorite.getUser().getId(),
                    "찜한 공구 마감 임박", "‘" + group.getTitle() + "’ 모집이 24시간 안에 마감됩니다.",
                    "/group-buys/" + groupId);
            } catch (DataIntegrityViolationException ignored) { /* another scheduler already sent it */ }
        }
    }
}
