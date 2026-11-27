package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.GroupBuyFavorite;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

public interface GroupBuyFavoriteRepository extends JpaRepository<GroupBuyFavorite, UUID> {
    boolean existsByUser_IdAndGroupBuy_Id(UUID userId, UUID groupBuyId);
    List<GroupBuyFavorite> findByUser_IdOrderByCreatedAtDesc(UUID userId);
    long deleteByUser_IdAndGroupBuy_Id(UUID userId, UUID groupBuyId);
    @EntityGraph(attributePaths = "user")
    List<GroupBuyFavorite> findByGroupBuy_Id(UUID groupBuyId);
    @Query("select favorite.groupBuy.id as groupId, count(favorite) as total from GroupBuyFavorite favorite where favorite.groupBuy.id in :groupIds group by favorite.groupBuy.id")
    List<GroupCount> countByGroupIds(@Param("groupIds") List<UUID> groupIds);

    interface GroupCount {
        UUID getGroupId();
        long getTotal();
    }
}
