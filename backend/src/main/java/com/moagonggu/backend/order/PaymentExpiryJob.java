package com.moagonggu.backend.order;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.*;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
@Component
@EnableScheduling
public class PaymentExpiryJob {
    private static final org.springframework.data.domain.Pageable BATCH = org.springframework.data.domain.PageRequest.of(0,100);
    private final GroupBuyOrderRepository orders;
    private final OrderService service;
    private java.util.UUID lastVisitedId;
    public PaymentExpiryJob(GroupBuyOrderRepository orders,OrderService service) { this.orders=orders;this.service=service; }
    @Scheduled(fixedDelayString="${orders.expiry-delay-ms:60000}",initialDelayString="${orders.expiry-initial-delay-ms:60000}")
    public void run() {
        var now = java.time.Instant.now();
        var ids = lastVisitedId == null ? orders.findExpiredIds(now,BATCH)
            : orders.findExpiredIdsAfter(lastVisitedId,now,BATCH);
        if (ids.isEmpty() && lastVisitedId != null) {
            lastVisitedId = null;
            ids = orders.findExpiredIds(now,BATCH);
        }
        for(var id:ids) {
            lastVisitedId = id;
            try { service.expire(id); }
            catch(RuntimeException failure) { org.slf4j.LoggerFactory.getLogger(getClass()).warn("Order expiry failed; retry after scan wraps ({})",failure.getClass().getSimpleName()); }
        }
    }
}
