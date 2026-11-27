package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.enums.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
import java.time.Instant;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupBuyOrderRepository extends JpaRepository<GroupBuyOrder, UUID> {
    @Query("""
        select order.groupBuy.id as groupId, count(order) as total
        from GroupBuyOrder order
        where order.groupBuy.id in :groupIds and order.createdAt >= :since
          and order.status <> com.moagonggu.backend.domain.enums.OrderStatus.CANCELLED
          and (order.status <> com.moagonggu.backend.domain.enums.OrderStatus.PENDING
               or order.paymentDeadline is null or order.paymentDeadline > :now)
        group by order.groupBuy.id
        """)
    List<GroupCount> countValidRecentByGroupIds(@Param("groupIds") List<UUID> groupIds,
        @Param("since") Instant since, @Param("now") Instant now);

    interface GroupCount {
        UUID getGroupId();
        long getTotal();
    }
    List<GroupBuyOrder> findByParticipant_IdAndStatusNotOrderByCreatedAtDesc(UUID participantId, OrderStatus status);
    List<GroupBuyOrder> findByParticipant_IdAndStatusNotAndGroupBuy_DeletedAtIsNullOrderByCreatedAtDesc(UUID participantId, OrderStatus status);
    List<GroupBuyOrder> findByParticipant_IdOrderByCreatedAtDesc(UUID participantId);
    java.util.Optional<GroupBuyOrder> findFirstByGroupBuy_IdAndParticipant_IdAndStatusNot(UUID groupBuyId, UUID participantId,OrderStatus status);
    java.util.Optional<GroupBuyOrder> findFirstByGroupBuy_IdAndParticipant_IdOrderByCreatedAtDescIdDesc(UUID groupBuyId,UUID participantId);
    java.util.Optional<GroupBuyOrder> findByParticipant_IdAndRequestKey(UUID participantId,UUID requestKey);
    java.util.Optional<GroupBuyOrder> findByIdAndParticipant_Id(UUID orderId, UUID participantId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select o from GroupBuyOrder o where o.id=:id")
    java.util.Optional<GroupBuyOrder> lockById(@org.springframework.data.repository.query.Param("id") UUID id);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select o from GroupBuyOrder o where o.groupBuy.id = :groupBuyId and o.status = :status order by o.id")
    List<GroupBuyOrder> lockByGroupBuyIdAndStatus(
        @org.springframework.data.repository.query.Param("groupBuyId") UUID groupBuyId,
        @org.springframework.data.repository.query.Param("status") OrderStatus status);
    List<GroupBuyOrder> findByGroupBuy_IdOrderByCreatedAtDesc(UUID groupBuyId);
    @org.springframework.data.jpa.repository.Query("select o.id from GroupBuyOrder o where o.status=com.moagonggu.backend.domain.enums.OrderStatus.PENDING and o.paymentDeadline <= :now order by o.id")
    List<UUID> findExpiredIds(@org.springframework.data.repository.query.Param("now") java.time.Instant now, org.springframework.data.domain.Pageable page);
    @Query(value = "select id from orders where status = 'PENDING' and payment_deadline <= :now and id > :afterId order by id", nativeQuery = true)
    List<UUID> findExpiredIdsAfter(@Param("afterId") UUID afterId, @Param("now") Instant now,
        org.springframework.data.domain.Pageable page);
    @org.springframework.data.jpa.repository.Query("select o.id from GroupBuyOrder o where o.groupBuy.id=:groupId and o.status=com.moagonggu.backend.domain.enums.OrderStatus.PENDING and o.paymentDeadline <= :now order by o.id")
    List<UUID> findExpiredIdsForGroup(@org.springframework.data.repository.query.Param("groupId") UUID groupId,
        @org.springframework.data.repository.query.Param("now") java.time.Instant now);
    boolean existsByGroupBuy_Id(UUID groupBuyId);
    long countByGroupBuy_Id(UUID groupBuyId);
    long countByGroupBuy_IdAndStatus(UUID groupBuyId,OrderStatus status);
    @org.springframework.data.jpa.repository.Query("""
        select distinct order.participant from GroupBuyOrder order
        where order.groupBuy.id = :groupBuyId
          and order.status <> com.moagonggu.backend.domain.enums.OrderStatus.CANCELLED
        """)
    List<com.moagonggu.backend.domain.User> findDistinctParticipantsForAnnouncements(
        @org.springframework.data.repository.query.Param("groupBuyId") UUID groupBuyId);

    @org.springframework.data.jpa.repository.Query(value = """
        SELECT COUNT(DISTINCT o.id)
        FROM orders o
        JOIN group_buys g ON g.id = o.group_buy_id
        LEFT JOIN shipments s ON s.order_id = o.id
        WHERE g.leader_id = :leaderId
          AND o.status = 'COMPLETED'
          AND s.status = 'DELIVERED'
          AND s.delivered_at IS NOT NULL
          AND NOT EXISTS (
            SELECT 1 FROM refund_requests r
            WHERE r.order_id = o.id AND r.status IN ('REQUESTED', 'REVIEWING', 'COMPLETED')
          )
        """, nativeQuery = true)
    long countCompletedTradesForLeader(@org.springframework.data.repository.query.Param("leaderId") UUID leaderId);

    @org.springframework.data.jpa.repository.Query(value = """
        SELECT COUNT(DISTINCT o.id)
        FROM orders o
        JOIN group_buys g ON g.id = o.group_buy_id
        JOIN shipments s ON s.order_id = o.id
        WHERE g.leader_id = :leaderId
          AND o.status IN ('CONFIRMED', 'COMPLETED')
          AND s.status = 'DELIVERED'
          AND s.delivered_at IS NOT NULL
          AND NOT EXISTS (
            SELECT 1 FROM refund_requests r
            WHERE r.order_id = o.id AND r.status IN ('REQUESTED', 'REVIEWING', 'COMPLETED')
          )
        """, nativeQuery = true)
    long countDeliveredTradesForLeader(@org.springframework.data.repository.query.Param("leaderId") UUID leaderId);

    @org.springframework.data.jpa.repository.Query(value = """
        SELECT COUNT(*)
        FROM orders o
        WHERE o.group_buy_id = :groupBuyId
          AND o.status NOT IN ('CANCELLED', 'COMPLETED')
        """, nativeQuery = true)
    long countUnfinishedTransactions(@org.springframework.data.repository.query.Param("groupBuyId") UUID groupBuyId);
}
