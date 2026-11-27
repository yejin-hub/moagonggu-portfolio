package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.GroupBuyAnnouncement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupBuyAnnouncementRepository extends JpaRepository<GroupBuyAnnouncement, UUID> {
    List<GroupBuyAnnouncement> findByGroupBuy_IdOrderByCreatedAtDesc(UUID groupBuyId);
    Optional<GroupBuyAnnouncement> findByIdAndGroupBuy_Id(UUID id, UUID groupBuyId);
}
