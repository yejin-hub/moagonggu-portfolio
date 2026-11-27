package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.OrderInquiry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderInquiryRepository extends JpaRepository<OrderInquiry, UUID> {
    List<OrderInquiry> findByOrder_IdOrderByCreatedAtDesc(UUID orderId);
    List<OrderInquiry> findByOrder_GroupBuy_IdOrderByCreatedAtDesc(UUID groupBuyId);
    long countByOrder_GroupBuy_IdAndAnsweredAtIsNull(UUID groupBuyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select inquiry from OrderInquiry inquiry where inquiry.id = :id")
    Optional<OrderInquiry> lockById(@Param("id") UUID id);
}
