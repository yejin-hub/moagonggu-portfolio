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
@Table(name = "second_payment_adjustments")
public class SecondPaymentAdjustment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "second_payment_id", nullable = false)
    private SecondPayment secondPayment;
    @Column(nullable = false, length = 100)
    private String label;
    @Column(nullable = false)
    private long amount;
    @Column(length = 500)
    private String description;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected SecondPaymentAdjustment() {}
    public SecondPaymentAdjustment(SecondPayment payment, String label, long amount, String description) {
        this.secondPayment = payment;
        this.label = label;
        this.amount = amount;
        this.description = description;
    }
    public UUID getId() { return id; }
    public String getLabel() { return label; }
    public long getAmount() { return amount; }
    public String getDescription() { return description; }
}
