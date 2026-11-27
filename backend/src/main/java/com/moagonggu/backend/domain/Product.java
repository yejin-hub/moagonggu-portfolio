package com.moagonggu.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "products", uniqueConstraints = {
    @UniqueConstraint(name = "uk_products_group_buy_slot", columnNames = {"group_buy_id", "slot_code"})
})
public class Product extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_buy_id", nullable = false)
    private GroupBuy groupBuy;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "stock_quantity", nullable = false)
    private int stockQuantity;

    @Column(name = "reserved_quantity", nullable = false)
    private int reservedQuantity;

    @Column(name = "slot_code", length = 80)
    private String slotCode;

    @Column(name="image_url", length=2048)
    private String imageUrl;
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String url) { imageUrl=url; }
    public void update(String name, String description, BigDecimal unitPrice, int stockQuantity, String slotCode, String imageUrl) {
        this.name=name;
        this.description=description;
        this.unitPrice=unitPrice;
        this.stockQuantity=stockQuantity;
        this.slotCode=slotCode;
        this.imageUrl=imageUrl;
    }
    public int getAvailableQuantity() { return Math.max(0, stockQuantity - reservedQuantity); }
    public void increaseStockTo(int quantity) {
        if (quantity<stockQuantity || quantity<reservedQuantity) throw new IllegalArgumentException("Stock cannot decrease");
        stockQuantity=quantity;
    }
    public void release(int quantity) {
        if (quantity<1 || reservedQuantity<quantity) throw new IllegalStateException("Invalid reservation");
        reservedQuantity-=quantity;
    }
    public void reserve(int quantity) {
        if (quantity < 1 || quantity > getAvailableQuantity()) {
            throw new IllegalArgumentException("Insufficient product inventory");
        }
        reservedQuantity += quantity;
    }

    protected Product() {
    }

    public Product(
            GroupBuy groupBuy,
            String name,
            String description,
            BigDecimal unitPrice,
            int stockQuantity,
            String slotCode) {
        this.groupBuy = groupBuy;
        this.name = name;
        this.description = description;
        this.unitPrice = unitPrice;
        this.stockQuantity = stockQuantity;
        this.slotCode = slotCode;
    }

    public UUID getId() {
        return id;
    }

    public GroupBuy getGroupBuy() {
        return groupBuy;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public int getStockQuantity() {
        return stockQuantity;
    }

    public int getReservedQuantity() {
        return reservedQuantity;
    }

    public String getSlotCode() {
        return slotCode;
    }
}
