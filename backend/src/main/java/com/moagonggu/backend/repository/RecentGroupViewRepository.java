package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.RecentGroupView;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecentGroupViewRepository extends JpaRepository<RecentGroupView, UUID> {
    Optional<RecentGroupView> findByUser_IdAndGroupBuy_Id(UUID userId, UUID groupBuyId);
    List<RecentGroupView> findByUser_IdOrderByViewedAtDesc(UUID userId);
    long deleteByUser_IdAndGroupBuy_Id(UUID userId, UUID groupBuyId);
    long deleteByUser_Id(UUID userId);
}
