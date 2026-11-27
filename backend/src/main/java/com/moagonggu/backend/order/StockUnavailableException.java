package com.moagonggu.backend.order;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class StockUnavailableException extends ResponseStatusException {
    private final UUID productId;
    private final int availableQuantity;

    public StockUnavailableException(UUID productId, int availableQuantity) {
        super(HttpStatus.CONFLICT, "재고가 부족합니다. 최신 잔여 수량을 확인해 주세요.");
        this.productId = productId;
        this.availableQuantity = availableQuantity;
    }

    public UUID getProductId() { return productId; }
    public int getAvailableQuantity() { return availableQuantity; }
}
