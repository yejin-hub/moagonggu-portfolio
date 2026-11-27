package com.moagonggu.backend.domain;

import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.domain.enums.PurchaseType;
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
@Table(name = "group_buys")
public class GroupBuy extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "leader_id", nullable = false)
    private User leader;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private GroupBuyStatus status;

    @Column(name = "recruitment_starts_at", nullable = false)
    private Instant recruitmentStartsAt;

    @Column(name = "recruitment_ends_at", nullable = false)
    private Instant recruitmentEndsAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private GroupBuyType type;

    @Column(name="cover_image_url", length=2048)
    private String coverImageUrl;
    @Column(name="submission_key")
    private UUID submissionKey;
    @Column(name="submission_hash", length=64)
    private String submissionHash;
    @Column(name="deleted_at")
    private Instant deletedAt;
    public String getCoverImageUrl() { return coverImageUrl; }
    public UUID getSubmissionKey() { return submissionKey; }
    public String getSubmissionHash() { return submissionHash; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setSubmission(UUID key, String hash, String image) { submissionKey=key; submissionHash=hash; coverImageUrl=image; }
    public void update(String title, String description, Instant startsAt, Instant endsAt, String coverImageUrl) {
        this.title=title;
        this.description=description;
        this.recruitmentStartsAt=startsAt;
        this.recruitmentEndsAt=endsAt;
        this.coverImageUrl=coverImageUrl;
    }
    public void softDelete(Instant deletedAt) { this.deletedAt=deletedAt; }
    @Column(length=80) private String categoryId;
    public String getCategoryId() {return categoryId;}
    public void setCategoryId(String categoryId) {this.categoryId=categoryId;}

    @Enumerated(EnumType.STRING)
    @Column(name="purchase_type", length=20)
    private PurchaseType purchaseType;
    @Column(name="purchase_country", length=100)
    private String purchaseCountry;
    public PurchaseType getPurchaseType() { return purchaseType; }
    public String getPurchaseCountry() { return purchaseCountry; }
    public void setPurchaseOrigin(PurchaseType type, String country) { purchaseType=type; purchaseCountry=country; }

    @Column(length=80) private String bankName;
    @Column(length=64) private String bankAccount;
    @Column(length=80) private String bankHolder;
    private Integer paymentHours;
    public String getBankName() { return bankName; }
    public String getBankAccount() { return bankAccount; }
    public String getBankHolder() { return bankHolder; }
    public int getPaymentHours() { return paymentHours == null ? 24 : paymentHours; }
    public void configureBank(String name,String account,String holder,int hours) { bankName=name;bankAccount=account;bankHolder=holder;paymentHours=hours; }

    protected GroupBuy() {
    }

    public GroupBuy(
            String title,
            String description,
            User leader,
            GroupBuyStatus status,
            Instant recruitmentStartsAt,
            Instant recruitmentEndsAt,
            GroupBuyType type) {
        this.title = title;
        this.description = description;
        this.leader = leader;
        this.status = status;
        this.recruitmentStartsAt = recruitmentStartsAt;
        this.recruitmentEndsAt = recruitmentEndsAt;
        this.type = type;
    }

    public UUID getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public User getLeader() {
        return leader;
    }

    public GroupBuyStatus getStatus() {
        return status;
    }

    public Instant getRecruitmentStartsAt() {
        return recruitmentStartsAt;
    }

    public Instant getRecruitmentEndsAt() {
        return recruitmentEndsAt;
    }

    public GroupBuyType getType() {
        return type;
    }
}
