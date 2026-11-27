package com.moagonggu.backend.domain;

import com.moagonggu.backend.domain.enums.ShipmentStatus;
import com.moagonggu.backend.domain.enums.DeliveryMethod;
import com.moagonggu.backend.domain.enums.RecipientStatus;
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
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shipments", uniqueConstraints = {
    @UniqueConstraint(name = "uk_shipments_carrier_tracking", columnNames = {"carrier", "tracking_number"})
})
public class Shipment extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private GroupBuyOrder order;

    @Column(name = "recipient_name", length = 80)
    private String recipientName;

    @Column(name = "recipient_phone", length = 32)
    private String recipientPhone;

    @Column(name = "postal_code", length = 20)
    private String postalCode;

    @Column(name = "address_line1", length = 255)
    private String addressLine1;

    @Column(name = "address_line2", length = 255)
    private String addressLine2;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_method", length = 20)
    private DeliveryMethod deliveryMethod;

    @Column(name = "store_name", length = 120)
    private String storeName;

    @Column(name = "store_address", length = 255)
    private String storeAddress;

    @Column(name = "store_id", length = 100)
    private String storeId;

    @Column(name = "carrier", length = 80)
    private String carrier;

    @Column(name = "tracking_number", length = 100)
    private String trackingNumber;

    @Column(name = "preparing_at")
    private Instant preparingAt;

    @Column(name = "shipped_at")
    private Instant shippedAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "receipt_confirmed_at")
    private Instant receiptConfirmedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_status", nullable = false, length = 32)
    private RecipientStatus recipientStatus = RecipientStatus.WAITING;

    private Instant recipientSubmittedAt;
    private int recipientRevision;
    private boolean recipientReviewRequired;
    private boolean lateSubmissionAllowed;
    private Instant settlementExcludedAt;
    private UUID settlementExcludedBy;
    @Column(length = 500) private String settlementExclusionReason;
    private int reminderCount;
    private Instant lastRemindedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ShipmentStatus status;

    protected Shipment() {
    }

    public Shipment(
            GroupBuyOrder order,
            String recipientName,
            String recipientPhone,
            String postalCode,
            String addressLine1,
            String addressLine2,
            ShipmentStatus status) {
        this.order = order;
        this.recipientName = recipientName;
        this.recipientPhone = recipientPhone;
        this.postalCode = postalCode;
        this.addressLine1 = addressLine1;
        this.addressLine2 = addressLine2;
        this.status = status;
        if (recipientName != null) deliveryMethod = DeliveryMethod.HOME;
    }

    public Shipment(GroupBuyOrder order, ShipmentStatus status) {
        this(order, null, null, null, null, null, status);
    }

    public UUID getId() {
        return id;
    }

    public GroupBuyOrder getOrder() {
        return order;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public String getRecipientPhone() {
        return recipientPhone;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public String getAddressLine1() {
        return addressLine1;
    }

    public String getAddressLine2() {
        return addressLine2;
    }

    public DeliveryMethod getDeliveryMethod() { return deliveryMethod; }
    public String getStoreName() { return storeName; }
    public String getStoreAddress() { return storeAddress; }
    public String getStoreId() { return storeId; }

    public String getCarrier() {
        return carrier;
    }

    public String getTrackingNumber() {
        return trackingNumber;
    }

    public ShipmentStatus getStatus() {
        return status;
    }

    public Instant getPreparingAt() {
        return preparingAt;
    }

    public Instant getShippedAt() {
        return shippedAt;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
    }

    public Instant getReceiptConfirmedAt() {
        return receiptConfirmedAt;
    }

    public void confirmReceipt(Instant now) {
        if (receiptConfirmedAt == null) receiptConfirmedAt = now;
    }

    public RecipientStatus getRecipientStatus() { return recipientStatus; }
    public Instant getRecipientSubmittedAt() { return recipientSubmittedAt; }
    public int getRecipientRevision() { return recipientRevision; }
    public boolean isRecipientReviewRequired() { return recipientReviewRequired; }
    public boolean isLateSubmissionAllowed() { return lateSubmissionAllowed; }
    public Instant getSettlementExcludedAt() { return settlementExcludedAt; }
    public UUID getSettlementExcludedBy() { return settlementExcludedBy; }
    public String getSettlementExclusionReason() { return settlementExclusionReason; }
    public int getReminderCount() { return reminderCount; }
    public Instant getLastRemindedAt() { return lastRemindedAt; }

    public void startPreparing(Instant now) {
        preparingAt = now;
        status = ShipmentStatus.PREPARING;
    }

    public void ship(String carrier, String trackingNumber, Instant now) {
        this.carrier = carrier;
        this.trackingNumber = trackingNumber;
        shippedAt = now;
        status = ShipmentStatus.SHIPPED;
    }

    public void correctTracking(String carrier, String trackingNumber) {
        this.carrier = carrier;
        this.trackingNumber = trackingNumber;
    }

    public void deliver(Instant now) {
        deliveredAt = now;
        status = ShipmentStatus.DELIVERED;
    }

    public void updateRecipient(DeliveryMethod method, String name, String phone, String postalCode,
            String addressLine1, String addressLine2, String storeName, String storeAddress, String storeId) {
        this.deliveryMethod = method;
        this.recipientName = name;
        this.recipientPhone = phone;
        this.postalCode = postalCode;
        this.addressLine1 = addressLine1;
        this.addressLine2 = addressLine2;
        this.storeName = storeName;
        this.storeAddress = storeAddress;
        this.storeId = storeId;
    }

    public void markRecipientSubmitted(Instant now, boolean changed) {
        recipientRevision++;
        recipientSubmittedAt = now;
        recipientStatus = RecipientStatus.SUBMITTED;
        recipientReviewRequired = changed && recipientRevision > 1;
        lateSubmissionAllowed = false;
        settlementExcludedAt = null;
        settlementExcludedBy = null;
        settlementExclusionReason = null;
    }

    public void markOverdue() {
        if (recipientStatus == RecipientStatus.WAITING) recipientStatus = RecipientStatus.OVERDUE;
    }

    public void remind(Instant now) {
        reminderCount++;
        lastRemindedAt = now;
    }

    public void excludeFromSettlement(UUID leaderId, String reason, Instant now) {
        recipientStatus = RecipientStatus.SETTLEMENT_EXCLUDED;
        settlementExcludedAt = now;
        settlementExcludedBy = leaderId;
        settlementExclusionReason = reason;
        lateSubmissionAllowed = false;
    }

    public void allowLateSubmission() {
        recipientStatus = RecipientStatus.OVERDUE;
        settlementExcludedAt = null;
        settlementExcludedBy = null;
        settlementExclusionReason = null;
        lateSubmissionAllowed = true;
    }

    public boolean hasValidRecipient() {
        if (recipientName == null || recipientName.isBlank() || recipientPhone == null || recipientPhone.isBlank()) return false;
        if (deliveryMethod == DeliveryMethod.HOME || deliveryMethod == null) {
            return postalCode != null && postalCode.matches("[0-9]{5}")
                && addressLine1 != null && !addressLine1.isBlank();
        }
        return storeName != null && !storeName.isBlank() && storeAddress != null && !storeAddress.isBlank();
    }
}
