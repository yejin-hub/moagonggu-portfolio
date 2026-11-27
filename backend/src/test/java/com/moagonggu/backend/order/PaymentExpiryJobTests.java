package com.moagonggu.backend.order;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

class PaymentExpiryJobTests {
    @Test
    void scansBeyondFirstHundredAndRetriesFailedOrdersAfterWrapping() {
        var orders = mock(GroupBuyOrderRepository.class);
        var service = mock(OrderService.class);
        var job = new PaymentExpiryJob(orders, service);
        var batch = PageRequest.of(0, 100);
        List<UUID> ids = IntStream.rangeClosed(1, 205)
            .mapToObj(number -> UUID.fromString("00000000-0000-0000-0000-" + String.format("%012d", number)))
            .toList();
        when(orders.findExpiredIds(any(Instant.class), eq(batch))).thenReturn(ids.subList(0, 100));
        when(orders.findExpiredIdsAfter(eq(ids.get(99)), any(Instant.class), eq(batch)))
            .thenReturn(ids.subList(100, 200));
        when(orders.findExpiredIdsAfter(eq(ids.get(199)), any(Instant.class), eq(batch)))
            .thenReturn(ids.subList(200, 205));
        when(orders.findExpiredIdsAfter(eq(ids.get(204)), any(Instant.class), eq(batch)))
            .thenReturn(List.of());
        doThrow(new IllegalStateException("persistent failure")).when(service).expire(ids.get(0));

        job.run();
        verify(service, times(100)).expire(any(UUID.class));
        job.run();
        verify(service, times(200)).expire(any(UUID.class));
        verify(service).expire(ids.get(100));
        job.run();
        verify(service, times(205)).expire(any(UUID.class));
        verify(service).expire(ids.get(204));
        job.run();
        verify(service, times(305)).expire(any(UUID.class));
        verify(service, times(2)).expire(ids.get(0));
    }
}
