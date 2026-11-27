package com.moagonggu.backend.domain;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "host_follows", uniqueConstraints =
    @UniqueConstraint(name = "uk_host_follows_follower_host", columnNames = {"follower_id", "host_id"}))
public class HostFollow extends AuditableEntity {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "follower_id", nullable = false)
    private User follower;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "host_id", nullable = false)
    private User host;

    protected HostFollow() {}
    public HostFollow(User follower, User host) { this.follower = follower; this.host = host; }
    public UUID getId() { return id; }
    public User getFollower() { return follower; }
    public User getHost() { return host; }
}
