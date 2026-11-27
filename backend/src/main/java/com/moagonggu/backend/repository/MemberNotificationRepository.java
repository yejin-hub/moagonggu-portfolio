package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.MemberNotification;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberNotificationRepository extends JpaRepository<MemberNotification, UUID> {
    List<MemberNotification> findTop50ByRecipient_IdOrderByCreatedAtDesc(UUID recipientId);
    long countByRecipient_IdAndReadAtIsNull(UUID recipientId);
    boolean existsByEventKey(String eventKey);
    Optional<MemberNotification> findByIdAndRecipient_Id(UUID id, UUID recipientId);

    @Modifying
    @Query("update MemberNotification n set n.readAt = :now where n.recipient.id = :recipientId and n.readAt is null")
    int markAllRead(@Param("recipientId") UUID recipientId, @Param("now") java.time.Instant now);
}
