package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.SecondPaymentBatch;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface SecondPaymentBatchRepository extends JpaRepository<SecondPaymentBatch, UUID> {
    Optional<SecondPaymentBatch> findFirstByGroupBuy_IdAndCurrentBatchTrue(UUID groupBuyId);
    Optional<SecondPaymentBatch> findByIdAndGroupBuy_Id(UUID batchId, UUID groupBuyId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from SecondPaymentBatch b where b.id = :id and b.currentBatch = true")
    Optional<SecondPaymentBatch> lockCurrentById(@Param("id") UUID id);
}
