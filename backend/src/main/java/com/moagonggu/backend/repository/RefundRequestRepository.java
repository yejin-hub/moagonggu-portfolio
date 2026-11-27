package com.moagonggu.backend.repository;
import com.moagonggu.backend.domain.RefundRequest;
import java.util.*;
import org.springframework.data.jpa.repository.*;
public interface RefundRequestRepository extends JpaRepository<RefundRequest,UUID>{
    Optional<RefundRequest> findByOrder_Id(UUID id);
    boolean existsByOrder_IdAndStatusIn(UUID orderId,Collection<RefundRequest.Status> statuses);
    boolean existsByOrder_GroupBuy_IdAndOrder_Participant_IdAndStatusIn(
        UUID groupBuyId, UUID participantId, Collection<RefundRequest.Status> statuses);
    List<RefundRequest> findByOrder_GroupBuy_IdOrderByCreatedAtDesc(UUID groupId);
    @Query("select r.order.id from RefundRequest r where r.accountCiphertext is not null and r.createdAt < :cutoff order by r.createdAt")
    List<UUID> findExpiredAccountOrderIds(@org.springframework.data.repository.query.Param("cutoff") java.time.Instant cutoff,org.springframework.data.domain.Pageable page);
}
