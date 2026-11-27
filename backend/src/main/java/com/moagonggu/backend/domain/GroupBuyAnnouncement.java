package com.moagonggu.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "group_buy_announcements")
public class GroupBuyAnnouncement extends AuditableEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_buy_id", nullable = false)
    private GroupBuy groupBuy;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, length = 3000)
    private String content;

    protected GroupBuyAnnouncement() {}

    public GroupBuyAnnouncement(GroupBuy groupBuy, User author, String title, String content) {
        this.groupBuy = groupBuy;
        this.author = author;
        update(title, content);
    }

    public void update(String title, String content) {
        this.title = title.strip();
        this.content = content.strip();
    }

    public UUID getId() { return id; }
    public GroupBuy getGroupBuy() { return groupBuy; }
    public User getAuthor() { return author; }
    public String getTitle() { return title; }
    public String getContent() { return content; }
}
