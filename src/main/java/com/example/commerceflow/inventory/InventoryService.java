package com.example.commerceflow.inventory;

import com.example.commerceflow.common.ConflictException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {
    private final InventoryRepository inventory;

    public InventoryService(InventoryRepository inventory) {
        this.inventory = inventory;
    }

    @Transactional
    public void reserve(Long productId, int quantity) {
        requirePositive(quantity);
        Inventory stock = locked(productId);
        if (stock.getAvailableQuantity() < quantity) {
            throw new ConflictException("库存不足");
        }
        stock.reserve(quantity);
    }

    @Transactional
    public void release(Long productId, int quantity) {
        requirePositive(quantity);
        Inventory stock = locked(productId);
        if (stock.getReservedQuantity() < quantity) {
            throw new ConflictException("释放数量超过已预占库存");
        }
        stock.release(quantity);
    }

    @Transactional
    public void confirm(Long productId, int quantity) {
        requirePositive(quantity);
        Inventory stock = locked(productId);
        if (stock.getReservedQuantity() < quantity) {
            throw new ConflictException("确认数量超过已预占库存");
        }
        stock.confirm(quantity);
    }

    private Inventory locked(Long productId) {
        return inventory.findLockedByProductId(productId)
                .orElseThrow(() -> new IllegalArgumentException("商品库存不存在: " + productId));
    }

    private static void requirePositive(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("库存数量必须大于 0");
        }
    }
}
