package com.moagonggu.backend.domain;

import com.moagonggu.backend.domain.enums.UserStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "users")
public class User extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "email", length = 320, unique = true)
    private String email;

    @Column(name = "display_name", nullable = false, length = 80)
    private String displayName;

    @Column(name = "avatar_url", length = 2048)
    private String avatarUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "password_hash", length = 100)
    private String passwordHash;
    @Column(name = "email_verified_at")
    private java.time.Instant emailVerifiedAt;
    @Column(name = "verification_hash", length = 64)
    private String verificationHash;
    @Column(name = "verification_expires_at")
    private java.time.Instant verificationExpiresAt;
    @Column(name = "nickname_configured", nullable = false)
    private boolean nicknameConfigured;

    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getPasswordHash() { return passwordHash; }
    public java.time.Instant getEmailVerifiedAt() { return emailVerifiedAt; }
    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getVerificationHash() { return verificationHash; }
    public boolean isNicknameConfigured() { return nicknameConfigured; }
    public void setEmailPassword(String hash) { passwordHash = hash; }
    public void changeNickname(String name) { displayName = name; nicknameConfigured = true; }
    public void issueVerification(String hash, java.time.Instant expires) {
        verificationHash = hash; verificationExpiresAt = expires;
    }
    public boolean canVerify(java.time.Instant now) {
        return passwordHash != null && status == UserStatus.PENDING && verificationHash != null
            && verificationExpiresAt != null && verificationExpiresAt.isAfter(now);
    }
    public void verifyEmail(java.time.Instant now) {
        emailVerifiedAt = now; status = UserStatus.ACTIVE;
        verificationHash = null; verificationExpiresAt = null;
    }

    protected User() {
    }

    public User(String email, String displayName, String avatarUrl, UserStatus status) {
        this.email = email;
        this.displayName = displayName;
        this.avatarUrl = avatarUrl;
        this.status = status;
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public UserStatus getStatus() {
        return status;
    }
}
