package com.moagonggu.backend.groupbuy;

import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.UserStatus;
import com.moagonggu.backend.repository.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InterestService {
    private static final int RECENT_LIMIT = 20;
    private final CurrentUserResolver currentUsers;
    private final UserRepository users;
    private final GroupBuyRepository groups;
    private final GroupBuyFavoriteRepository favorites;
    private final HostFollowRepository follows;
    private final RecentGroupViewRepository recentViews;
    private final GroupBuyService groupBuys;

    public InterestService(CurrentUserResolver currentUsers, UserRepository users, GroupBuyRepository groups,
            GroupBuyFavoriteRepository favorites, HostFollowRepository follows,
            RecentGroupViewRepository recentViews, GroupBuyService groupBuys) {
        this.currentUsers = currentUsers; this.users = users; this.groups = groups;
        this.favorites = favorites; this.follows = follows; this.recentViews = recentViews;
        this.groupBuys = groupBuys;
    }

    @Transactional(readOnly = true)
    public State favoriteState(UUID groupId, Authentication authentication) {
        User user = currentUsers.requireConfigured(authentication);
        requireGroup(groupId);
        return new State(favorites.existsByUser_IdAndGroupBuy_Id(user.getId(), groupId));
    }

    @Transactional
    public State favorite(UUID groupId, Authentication authentication) {
        User user = currentUsers.requireConfigured(authentication);
        GroupBuy group = requireGroup(groupId);
        if (!favorites.existsByUser_IdAndGroupBuy_Id(user.getId(), groupId))
            favorites.save(new GroupBuyFavorite(user, group));
        return new State(true);
    }

    @Transactional
    public State unfavorite(UUID groupId, Authentication authentication) {
        User user = currentUsers.requireConfigured(authentication);
        favorites.deleteByUser_IdAndGroupBuy_Id(user.getId(), groupId);
        return new State(false);
    }

    @Transactional(readOnly = true)
    public List<SavedGroup> favorites(Authentication authentication) {
        User user = currentUsers.requireConfigured(authentication);
        return favorites.findByUser_IdOrderByCreatedAtDesc(user.getId()).stream()
            .filter(item -> item.getGroupBuy().getDeletedAt() == null)
            .map(item -> new SavedGroup(groupBuys.summary(item.getGroupBuy()), item.getCreatedAt()))
            .toList();
    }

    @Transactional(readOnly = true)
    public State followState(UUID hostId, Authentication authentication) {
        User user = currentUsers.requireConfigured(authentication);
        requireHost(hostId);
        return new State(follows.existsByFollower_IdAndHost_Id(user.getId(), hostId));
    }

    @Transactional
    public State follow(UUID hostId, Authentication authentication) {
        User follower = currentUsers.requireConfigured(authentication);
        if (follower.getId().equals(hostId))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot follow yourself");
        User host = requireHost(hostId);
        if (!follows.existsByFollower_IdAndHost_Id(follower.getId(), hostId))
            follows.save(new HostFollow(follower, host));
        return new State(true);
    }

    @Transactional
    public State unfollow(UUID hostId, Authentication authentication) {
        User follower = currentUsers.requireConfigured(authentication);
        follows.deleteByFollower_IdAndHost_Id(follower.getId(), hostId);
        return new State(false);
    }

    @Transactional(readOnly = true)
    public List<FollowedHost> follows(Authentication authentication) {
        User user = currentUsers.requireConfigured(authentication);
        return follows.findByFollower_IdOrderByCreatedAtDesc(user.getId()).stream()
            .filter(item -> item.getHost().getStatus() == UserStatus.ACTIVE)
            .map(item -> new FollowedHost(item.getHost().getId(), item.getHost().getDisplayName(),
                groups.findByLeader_IdAndDeletedAtIsNullOrderByCreatedAtDesc(item.getHost().getId()).stream()
                    .map(groupBuys::summary).toList(), item.getCreatedAt()))
            .toList();
    }

    @Transactional
    public void recordView(UUID groupId, Authentication authentication) {
        User user = currentUsers.requireConfigured(authentication);
        GroupBuy group = requireGroup(groupId);
        Instant now = Instant.now();
        RecentGroupView view = recentViews.findByUser_IdAndGroupBuy_Id(user.getId(), groupId)
            .orElseGet(() -> new RecentGroupView(user, group, now));
        view.touch(now);
        recentViews.save(view);
        List<RecentGroupView> all = recentViews.findByUser_IdOrderByViewedAtDesc(user.getId());
        if (all.size() > RECENT_LIMIT) recentViews.deleteAll(all.subList(RECENT_LIMIT, all.size()));
    }

    @Transactional(readOnly = true)
    public List<ViewedGroup> recent(Authentication authentication) {
        User user = currentUsers.requireConfigured(authentication);
        return recentViews.findByUser_IdOrderByViewedAtDesc(user.getId()).stream()
            .filter(item -> item.getGroupBuy().getDeletedAt() == null)
            .limit(RECENT_LIMIT)
            .map(item -> new ViewedGroup(groupBuys.summary(item.getGroupBuy()), item.getViewedAt()))
            .toList();
    }

    @Transactional
    public void deleteRecent(UUID groupId, Authentication authentication) {
        User user = currentUsers.requireConfigured(authentication);
        recentViews.deleteByUser_IdAndGroupBuy_Id(user.getId(), groupId);
    }

    @Transactional
    public void clearRecent(Authentication authentication) {
        User user = currentUsers.requireConfigured(authentication);
        recentViews.deleteByUser_Id(user.getId());
    }

    private GroupBuy requireGroup(UUID id) {
        return groups.findByIdAndDeletedAtIsNull(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Group buy not found"));
    }

    private User requireHost(UUID id) {
        return users.findById(id).filter(user -> user.getStatus() == UserStatus.ACTIVE)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Host not found"));
    }

    public record State(boolean active) {}
    public record SavedGroup(GroupBuyDtos.Summary groupBuy, Instant savedAt) {}
    public record ViewedGroup(GroupBuyDtos.Summary groupBuy, Instant viewedAt) {}
    public record FollowedHost(UUID id, String nickname, List<GroupBuyDtos.Summary> groupBuys, Instant followedAt) {}
}
