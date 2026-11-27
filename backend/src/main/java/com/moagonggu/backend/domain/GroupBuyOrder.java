package com.moagonggu.backend.domain;

import com.moagonggu.backend.domain.enums.OrderStatus;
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

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "orders")
public class GroupBuyOrder extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_buy_id", nullable = false)
    private GroupBuy groupBuy;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "participant_id", nullable = false)
    private User participant;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private OrderStatus status;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;
    private UUID requestKey;
    @Column(length=64) private String requestFingerprint;
    public UUID getRequestKey(){return requestKey;}
    public String getRequestFingerprint(){return requestFingerprint;}
    public void identifyRequest(UUID key,String fingerprint){requestKey=key;requestFingerprint=fingerprint;}
    public void finishRefund(String reason,java.time.Instant now){
        if(status!=OrderStatus.CONFIRMED)throw new IllegalStateException("Only confirmed orders can finish a paid refund");
        status=OrderStatus.CANCELLED;cancellationReason=reason;cancelledAt=now;
    }

    @Column(length=80) private String bankName;
    @Column(length=64) private String bankAccount;
    @Column(length=80) private String bankHolder;
    private java.time.Instant paymentDeadline;
    public String getBankName() { return bankName; }
    public String getBankAccount() { return bankAccount; }
    public String getBankHolder() { return bankHolder; }
    public java.time.Instant getPaymentDeadline() { return paymentDeadline; }
    public void snapshotPayment(java.time.Instant now) {
        bankName=groupBuy.getBankName();bankAccount=groupBuy.getBankAccount();bankHolder=groupBuy.getBankHolder();
        paymentDeadline=now.plusSeconds(24 * 3600L);
    }
    public void confirmPayment() { status=OrderStatus.CONFIRMED; }
    public void completeTransaction() {
        if (status != OrderStatus.CONFIRMED) {
            throw new IllegalStateException("Only confirmed orders can complete a transaction");
        }
        status = OrderStatus.COMPLETED;
    }
    @Column(length=500) private String cancellationReason;
    private java.time.Instant cancelledAt;
    public String getCancellationReason() { return cancellationReason; }
    public java.time.Instant getCancelledAt() { return cancelledAt; }
    public void cancelPayment(String reason, java.time.Instant now) {
        if (status!=OrderStatus.PENDING) throw new IllegalStateException("Only pending orders can be cancelled");
        status=OrderStatus.CANCELLED;
        cancellationReason=reason;
        cancelledAt=now;
    }

    protected GroupBuyOrder() {
    }

    public GroupBuyOrder(GroupBuy groupBuy, User participant, OrderStatus status, BigDecimal totalAmount) {
        this.groupBuy = groupBuy;
        this.participant = participant;
        this.status = status;
        this.totalAmount = totalAmount;
    }

    public UUID getId() {
        return id;
    }

    public GroupBuy getGroupBuy() {
        return groupBuy;
    }

    public User getParticipant() {
        return participant;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }
}
