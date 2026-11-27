package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    java.util.List<Product> findByGroupBuyIdOrderByCreatedAtAscIdAsc(UUID groupBuyId);
    long countByGroupBuy_Id(UUID groupBuyId);
    @Query("select (count(product) > 0) from Product product where product.groupBuy.id = :groupBuyId and product.stockQuantity > product.reservedQuantity")
    boolean existsAvailableByGroupBuyId(@Param("groupBuyId") UUID groupBuyId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select product from Product product where product.groupBuy.id = :groupBuyId order by product.id")
    java.util.List<Product> lockByGroupBuyIdOrderById(@Param("groupBuyId") UUID groupBuyId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select product from Product product where product.id in :ids order by product.id")
    java.util.List<Product> lockAllByIdInOrderById(@Param("ids") java.util.Collection<UUID> ids);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Transactional
    @Query("""
        UPDATE Product product
        SET product.reservedQuantity = product.reservedQuantity + :quantity
        WHERE product.id = :productId
          AND :quantity > 0
          AND product.reservedQuantity + :quantity <= product.stockQuantity
        """)
    int reserveIfAvailable(@Param("productId") UUID productId, @Param("quantity") int quantity);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Transactional
    @Query("""
        UPDATE Product product
        SET product.reservedQuantity = product.reservedQuantity - :quantity
        WHERE product.id = :productId
          AND :quantity > 0
          AND product.reservedQuantity >= :quantity
        """)
    int releaseReservation(@Param("productId") UUID productId, @Param("quantity") int quantity);
}
