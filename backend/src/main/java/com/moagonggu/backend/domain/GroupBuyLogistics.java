package com.moagonggu.backend.domain;

import com.moagonggu.backend.domain.enums.LogisticsStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.PreUpdate;

@Entity
@Table(name = "group_buy_logistics")
public class GroupBuyLogistics {
    @Id
    @Column(name = "group_buy_id")
    private UUID groupBuyId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_buy_id")
    private GroupBuy groupBuy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private LogisticsStatus status;

    @Column(name = "arrived_at")
    private Instant arrivedAt;

    @Column(name = "arrived_by")
    private UUID arrivedBy;

    @Column(name = "recipient_deadline")
    private Instant recipientDeadline;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected GroupBuyLogistics() {}

    public GroupBuyLogistics(GroupBuy groupBuy) {
        this.groupBuy = groupBuy;
        this.status = LogisticsStatus.NOT_STARTED;
    }

    public LogisticsStatus getStatus() { return status; }
    public Instant getArrivedAt() { return arrivedAt; }
    public UUID getArrivedBy() { return arrivedBy; }
    public Instant getRecipientDeadline() { return recipientDeadline; }

    public void setRecipientDeadline(Instant deadline) {
        if (status != LogisticsStatus.ARRIVED) throw new IllegalStateException("Domestic arrival is required");
        recipientDeadline = deadline;
    }

    @PreUpdate
    protected void updateTimestamp() { updatedAt = Instant.now(); }

    public void advance(LogisticsStatus next, UUID userId, Instant now) {
        if (next.ordinal() != status.ordinal() + 1) {
            throw new IllegalStateException("Logistics stages must advance one step at a time");
        }
        status = next;
        if (next == LogisticsStatus.ARRIVED) {
            arrivedAt = now;
            arrivedBy = userId;
        }
    }
}
