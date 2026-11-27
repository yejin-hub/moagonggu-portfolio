package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.GroupBuyLogistics;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface GroupBuyLogisticsRepository extends JpaRepository<GroupBuyLogistics, UUID> {
    Optional<GroupBuyLogistics> findByGroupBuyId(UUID groupBuyId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from GroupBuyLogistics l where l.groupBuyId = :groupBuyId")
    Optional<GroupBuyLogistics> lockByGroupBuyId(@Param("groupBuyId") UUID groupBuyId);
}
