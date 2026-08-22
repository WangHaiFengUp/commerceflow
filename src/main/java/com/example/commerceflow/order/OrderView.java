package com.example.commerceflow.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderView(
        UUID id,
        String orderNo,
        OrderStatus status,
        BigDecimal totalAmount,
        Instant expiresAt,
        Instant createdAt,
        List<ItemView> items) {

    public static OrderView from(CustomerOrder order) {
        return new OrderView(
                order.getId(), order.getOrderNo(), order.getStatus(), order.getTotalAmount(),
                order.getExpiresAt(), order.getCreatedAt(),
                order.getItems().stream().map(ItemView::from).toList());
    }

    public record ItemView(Long productId, String productName, BigDecimal unitPrice, int quantity, BigDecimal subtotal) {
        static ItemView from(OrderItem item) {
            return new ItemView(item.getProductId(), item.getProductName(), item.getUnitPrice(), item.getQuantity(), item.getSubtotal());
        }
    }
}
