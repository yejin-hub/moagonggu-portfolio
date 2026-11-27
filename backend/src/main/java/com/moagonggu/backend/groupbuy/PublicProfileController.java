package com.moagonggu.backend.groupbuy;

import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.UserStatus;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.UserRepository;
import com.moagonggu.backend.review.TrustService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/profiles")
public class PublicProfileController {
    private final UserRepository users;
    private final GroupBuyRepository groups;
    private final TrustService trust;

    public PublicProfileController(UserRepository users, GroupBuyRepository groups, TrustService trust) {
        this.users = users;
        this.groups = groups;
        this.trust = trust;
    }

    @GetMapping("/{userId}")
    @Transactional(readOnly = true)
    public ProfileResponse get(@PathVariable UUID userId) {
        User user = users.findById(userId).filter(value -> value.getStatus() == UserStatus.ACTIVE)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "공구장 프로필을 찾을 수 없습니다."));
        List<GroupBuyDtos.Summary> publicGroups = groups.findByLeader_IdAndDeletedAtIsNullOrderByCreatedAtDesc(userId)
            .stream().map(GroupBuyDtos.Summary::from).toList();
        TrustService.TrustSummary trustSummary = trust.forProfile(userId);
        return new ProfileResponse(user.getId(), user.getDisplayName(), user.getCreatedAt(),
            groups.countByLeader_IdAndDeletedAtIsNull(userId), publicGroups,
            trustSummary.trustScore(), trustSummary.trustDataSufficient(),
            trustSummary.completedTransactionCount(), trustSummary.deliveryEvidenceCount(),
            trustSummary.publicReviewCount(), trustSummary.averageReviewRating(), trustSummary.reviews());
    }

    public record ProfileResponse(UUID id, String nickname, Instant joinedAt, long groupBuyCount,
        List<GroupBuyDtos.Summary> groupBuys, Double trustScore, boolean trustDataSufficient,
        long completedTransactionCount, long deliveryEvidenceCount, long publicReviewCount,
        Double averageReviewRating, List<TrustService.PublicReview> reviews) {}
}
