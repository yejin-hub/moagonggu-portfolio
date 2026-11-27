package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.SecondPayment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface SecondPaymentRepository extends JpaRepository<SecondPayment, UUID> {
    List<SecondPayment> findByBatch_IdOrderByOrder_IdAsc(UUID batchId);
    Optional<SecondPayment> findByBatch_IdAndOrder_Id(UUID batchId, UUID orderId);
    Optional<SecondPayment> findFirstByOrder_IdAndBatch_CurrentBatchTrue(UUID orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from SecondPayment p where p.batch.id = :batchId and p.order.id = :orderId")
    Optional<SecondPayment> lockByBatchAndOrder(@Param("batchId") UUID batchId, @Param("orderId") UUID orderId);
}
