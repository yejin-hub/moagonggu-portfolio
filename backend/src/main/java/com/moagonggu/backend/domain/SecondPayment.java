package com.moagonggu.backend.domain;

import com.moagonggu.backend.domain.enums.SecondPaymentStatus;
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
@Table(name = "second_payments")
public class SecondPayment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false)
    private SecondPaymentBatch batch;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private GroupBuyOrder order;

    @Column(name = "participant_id", nullable = false)
    private UUID participantId;

    @Column(name = "international_share", nullable = false)
    private long internationalShare;

    @Column(name = "domestic_fee", nullable = false)
    private long domesticFee;

    @Column(name = "additional_fee", nullable = false)
    private long additionalFee;

    @Column(name = "total_amount", nullable = false)
    private long totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SecondPaymentStatus status;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "confirmed_by")
    private UUID confirmedBy;

    @Column(name = "payment_reported_at")
    private Instant paymentReportedAt;

    @Column(name = "payment_reported_by")
    private UUID paymentReportedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected SecondPayment() {}

    public SecondPayment(SecondPaymentBatch batch, GroupBuyOrder order, long internationalShare,
            long domesticFee, long additionalFee) {
        this.batch = batch;
        this.order = order;
        this.participantId = order.getParticipant().getId();
        this.internationalShare = internationalShare;
        this.domesticFee = domesticFee;
        this.additionalFee = additionalFee;
        this.totalAmount = Math.addExact(Math.addExact(internationalShare, domesticFee), additionalFee);
        this.status = totalAmount == 0 ? SecondPaymentStatus.NO_PAYMENT : SecondPaymentStatus.PENDING;
    }

    public UUID getId() { return id; }
    public SecondPaymentBatch getBatch() { return batch; }
    public GroupBuyOrder getOrder() { return order; }
    public UUID getParticipantId() { return participantId; }
    public long getInternationalShare() { return internationalShare; }
    public long getDomesticFee() { return domesticFee; }
    public long getAdditionalFee() { return additionalFee; }
    public long getTotalAmount() { return totalAmount; }
    public SecondPaymentStatus getStatus() { return status; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public UUID getConfirmedBy() { return confirmedBy; }
    public Instant getPaymentReportedAt() { return paymentReportedAt; }
    public UUID getPaymentReportedBy() { return paymentReportedBy; }
    public void reportPayment(UUID userId, Instant now) {
        if (status != SecondPaymentStatus.PENDING) throw new IllegalStateException("Payment is not pending");
        if (paymentReportedAt == null) {
            paymentReportedBy = userId;
            paymentReportedAt = now;
        }
    }
    public void confirm(UUID userId, Instant now) {
        if (status != SecondPaymentStatus.PENDING) throw new IllegalStateException("Payment is not pending");
        status = SecondPaymentStatus.CONFIRMED;
        confirmedBy = userId;
        confirmedAt = now;
    }

    public void preservePriorState(SecondPayment previous, boolean preserveReport) {
        if (previous.status == SecondPaymentStatus.CONFIRMED) {
            requireSameAmount(previous);
            status = previous.status;
            confirmedAt = previous.confirmedAt;
            confirmedBy = previous.confirmedBy;
        } else if (previous.status == SecondPaymentStatus.NO_PAYMENT) {
            requireSameAmount(previous);
            status = previous.status;
        } else if (preserveReport && previous.paymentReportedAt != null) {
            paymentReportedAt = previous.paymentReportedAt;
            paymentReportedBy = previous.paymentReportedBy;
        }
    }

    private void requireSameAmount(SecondPayment previous) {
        if (previous.totalAmount != totalAmount || previous.internationalShare != internationalShare
            || previous.domesticFee != domesticFee || previous.additionalFee != additionalFee) {
            throw new IllegalArgumentException("Prior payment amount changed");
        }
    }
}
