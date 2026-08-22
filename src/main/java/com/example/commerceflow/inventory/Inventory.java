package com.example.commerceflow.inventory;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "inventory")
public class Inventory {
    @Id
    private Long productId;
    private int totalQuantity;
    private int reservedQuantity;
    @Version
    private long version;

    protected Inventory() {}

    public Long getProductId() { return productId; }
    public int getTotalQuantity() { return totalQuantity; }
    public int getReservedQuantity() { return reservedQuantity; }
    public int getAvailableQuantity() { return totalQuantity - reservedQuantity; }

    void reserve(int quantity) {
        reservedQuantity += quantity;
    }

    void release(int quantity) {
        reservedQuantity -= quantity;
    }

    void confirm(int quantity) {
        reservedQuantity -= quantity;
        totalQuantity -= quantity;
    }
}
