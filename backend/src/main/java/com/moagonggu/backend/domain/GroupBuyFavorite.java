package com.moagonggu.backend.domain;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "group_buy_favorites", uniqueConstraints =
    @UniqueConstraint(name = "uk_group_buy_favorites_user_group", columnNames = {"user_id", "group_buy_id"}))
public class GroupBuyFavorite extends AuditableEntity {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "group_buy_id", nullable = false)
    private GroupBuy groupBuy;

    protected GroupBuyFavorite() {}
    public GroupBuyFavorite(User user, GroupBuy groupBuy) { this.user = user; this.groupBuy = groupBuy; }
    public UUID getId() { return id; }
    public User getUser() { return user; }
    public GroupBuy getGroupBuy() { return groupBuy; }
}
