package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface ShipmentRepository extends JpaRepository<Shipment, UUID> {
    Optional<Shipment> findByOrder_Id(UUID orderId);
}
