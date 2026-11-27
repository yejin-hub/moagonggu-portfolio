package com.moagonggu.backend.domain;

import com.moagonggu.backend.domain.enums.SettlementStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "settlements")
public class Settlement extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private GroupBuyOrder order;

    @Column(name = "first_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal firstAmount = BigDecimal.ZERO;

    @Column(name = "first_paid_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal firstPaidAmount = BigDecimal.ZERO;

    @Column(name = "second_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal secondAmount = BigDecimal.ZERO;

    @Column(name = "second_paid_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal secondPaidAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private SettlementStatus status;

    protected Settlement() {
    }

    public Settlement(GroupBuyOrder order, BigDecimal firstAmount, BigDecimal secondAmount, SettlementStatus status) {
        this.order = order;
        this.firstAmount = firstAmount;
        this.secondAmount = secondAmount;
        this.status = status;
    }

    public UUID getId() {
        return id;
    }

    public GroupBuyOrder getOrder() {
        return order;
    }

    public BigDecimal getFirstAmount() {
        return firstAmount;
    }

    public BigDecimal getFirstPaidAmount() {
        return firstPaidAmount;
    }

    public BigDecimal getSecondAmount() {
        return secondAmount;
    }

    public BigDecimal getSecondPaidAmount() {
        return secondPaidAmount;
    }

    public SettlementStatus getStatus() {
        return status;
    }
}
