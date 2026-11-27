package com.moagonggu.backend.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "recent_group_views", uniqueConstraints =
    @UniqueConstraint(name = "uk_recent_group_views_user_group", columnNames = {"user_id", "group_buy_id"}))
public class RecentGroupView extends AuditableEntity {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "group_buy_id", nullable = false)
    private GroupBuy groupBuy;
    @Column(name = "viewed_at", nullable = false)
    private Instant viewedAt;

    protected RecentGroupView() {}
    public RecentGroupView(User user, GroupBuy groupBuy, Instant viewedAt) {
        this.user = user; this.groupBuy = groupBuy; this.viewedAt = viewedAt;
    }
    public UUID getId() { return id; }
    public User getUser() { return user; }
    public GroupBuy getGroupBuy() { return groupBuy; }
    public Instant getViewedAt() { return viewedAt; }
    public void touch(Instant viewedAt) { this.viewedAt = viewedAt; }
}
