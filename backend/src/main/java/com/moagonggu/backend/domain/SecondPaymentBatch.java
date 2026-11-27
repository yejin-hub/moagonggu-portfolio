package com.moagonggu.backend.domain;

import com.moagonggu.backend.domain.enums.AllocationMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
@Table(name = "second_payment_batches")
public class SecondPaymentBatch {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_buy_id", nullable = false)
    private GroupBuy groupBuy;

    @Column(name = "international_total", nullable = false)
    private long internationalTotal;

    @Column(name = "participant_count", nullable = false)
    private int participantCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "allocation_method", nullable = false, length = 24)
    private AllocationMethod allocationMethod;

    @Column(name = "bank_name", nullable = false, length = 80)
    private String bankName;

    @Column(name = "bank_account", nullable = false, length = 64)
    private String bankAccount;

    @Column(name = "bank_holder", nullable = false, length = 80)
    private String bankHolder;

    @Column(name = "payment_deadline", nullable = false)
    private Instant paymentDeadline;

    @Column(name = "current_batch", nullable = false)
    private boolean currentBatch = true;

    @Column(name = "correction_reason", length = 500)
    private String correctionReason;

    @Column(name = "supersedes_id")
    private UUID supersedesId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SecondPaymentBatch() {}

    public SecondPaymentBatch(GroupBuy groupBuy, long internationalTotal, int participantCount,
            AllocationMethod allocationMethod, String bankName, String bankAccount, String bankHolder,
            Instant paymentDeadline, UUID createdBy, UUID supersedesId, String correctionReason) {
        this.groupBuy = groupBuy;
        this.internationalTotal = internationalTotal;
        this.participantCount = participantCount;
        this.allocationMethod = allocationMethod;
        this.bankName = bankName;
        this.bankAccount = bankAccount;
        this.bankHolder = bankHolder;
        this.paymentDeadline = paymentDeadline;
        this.createdBy = createdBy;
        this.supersedesId = supersedesId;
        this.correctionReason = correctionReason;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public GroupBuy getGroupBuy() { return groupBuy; }
    public long getInternationalTotal() { return internationalTotal; }
    public int getParticipantCount() { return participantCount; }
    public AllocationMethod getAllocationMethod() { return allocationMethod; }
    public String getBankName() { return bankName; }
    public String getBankAccount() { return bankAccount; }
    public String getBankHolder() { return bankHolder; }
    public Instant getPaymentDeadline() { return paymentDeadline; }
    public boolean isCurrentBatch() { return currentBatch; }
    public String getCorrectionReason() { return correctionReason; }
    public UUID getSupersedesId() { return supersedesId; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public void archive() { currentBatch = false; }
}
