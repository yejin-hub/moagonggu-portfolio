package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.SecondPaymentAdjustment;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SecondPaymentAdjustmentRepository extends JpaRepository<SecondPaymentAdjustment, UUID> {
    List<SecondPaymentAdjustment> findBySecondPayment_IdOrderByCreatedAtAsc(UUID secondPaymentId);
}
