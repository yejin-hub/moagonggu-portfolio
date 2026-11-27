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
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "member_notifications")
public class MemberNotification {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_id", nullable = false)
    private User recipient;

    @Column(name = "event_key", nullable = false, unique = true, length = 180)
    private String eventKey;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(nullable = false, length = 500)
    private String content;

    @Column(name = "target_path", nullable = false, length = 500)
    private String targetPath;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "read_at")
    private Instant readAt;

    protected MemberNotification() {}

    public MemberNotification(User recipient, String eventKey, String title, String content,
            String targetPath, Instant now) {
        this.recipient = recipient;
        this.eventKey = eventKey;
        this.title = title;
        this.content = content;
        this.targetPath = targetPath;
        this.createdAt = now;
    }

    public UUID getId() { return id; }
    public UUID getRecipientId() { return recipient.getId(); }
    public String getEventKey() { return eventKey; }
    public String getTitle() { return title; }
    public String getContent() { return content; }
    public String getTargetPath() { return targetPath; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReadAt() { return readAt; }
    public void markRead(Instant now) { if (readAt == null) readAt = now; }
}
