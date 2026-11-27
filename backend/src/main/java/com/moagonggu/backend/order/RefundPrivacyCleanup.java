package com.moagonggu.backend.order;
import com.moagonggu.backend.repository.RefundRequestRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
@Component
public class RefundPrivacyCleanup{
    private final RefundRequestRepository refunds;private final RefundService service;
    public RefundPrivacyCleanup(RefundRequestRepository refunds,RefundService service){this.refunds=refunds;this.service=service;}
    @Scheduled(fixedDelay=3600000,initialDelay=3600000)
    public void run(){
        Instant cutoff=Instant.now().minusSeconds(30L*86400);
        for(var id:refunds.findExpiredAccountOrderIds(cutoff,org.springframework.data.domain.PageRequest.of(0,100))){
            try{service.eraseExpiredAccount(id,cutoff);}catch(RuntimeException failure){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Refund account cleanup deferred ({})",failure.getClass().getSimpleName());}
        }
    }
}
