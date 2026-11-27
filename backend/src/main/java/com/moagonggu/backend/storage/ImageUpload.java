package com.moagonggu.backend.storage;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="image_uploads")
public class ImageUpload {
    @Id private UUID id;
    @Column(name="owner_id", nullable=false) private UUID ownerId;
    @Column(name="object_key", nullable=false, length=300) private String objectKey;
    @Column(name="public_url", nullable=false, length=2048) private String publicUrl;
    @Column(name="created_at", nullable=false) private Instant createdAt;
    @Column(name="attached_group_id") private UUID attachedGroupId;
    protected ImageUpload() {}
    public ImageUpload(UUID id, UUID owner, String key, String url) { this.id=id; ownerId=owner; objectKey=key; publicUrl=url; createdAt=Instant.now(); }
    public UUID getId() { return id; }
    public UUID getOwnerId() { return ownerId; }
    public String getObjectKey() { return objectKey; }
    public String getPublicUrl() { return publicUrl; }
    public UUID getAttachedGroupId() { return attachedGroupId; }
    public void attach(UUID group) { attachedGroupId=group; }
}
