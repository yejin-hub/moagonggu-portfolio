package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.OrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {
    List<OrderItem> findByOrder_IdOrderByProduct_IdAsc(UUID orderId);
}
