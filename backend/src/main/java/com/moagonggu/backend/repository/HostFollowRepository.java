package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.HostFollow;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HostFollowRepository extends JpaRepository<HostFollow, UUID> {
    boolean existsByFollower_IdAndHost_Id(UUID followerId, UUID hostId);
    List<HostFollow> findByFollower_IdOrderByCreatedAtDesc(UUID followerId);
    long deleteByFollower_IdAndHost_Id(UUID followerId, UUID hostId);
}
