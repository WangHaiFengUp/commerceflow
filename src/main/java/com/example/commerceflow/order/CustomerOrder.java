package com.example.commerceflow.order;

import com.example.commerceflow.catalog.Product;
import com.example.commerceflow.common.ConflictException;
import com.example.commerceflow.security.AppUser;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "orders")
public class CustomerOrder {
    @Id
    private UUID id;
    private String orderNo;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private AppUser user;
    @Enumerated(EnumType.STRING)
    private OrderStatus status;
    private BigDecimal totalAmount;
    private String idempotencyKey;
    private Instant expiresAt;
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private long version;
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    protected CustomerOrder() {}

    public CustomerOrder(AppUser user, String idempotencyKey, Instant expiresAt) {
        this.id = UUID.randomUUID();
        this.orderNo = "CF" + System.currentTimeMillis() + id.toString().substring(0, 6).toUpperCase();
        this.user = user;
        this.idempotencyKey = idempotencyKey;
        this.status = OrderStatus.PENDING_PAYMENT;
        this.totalAmount = BigDecimal.ZERO;
        this.expiresAt = expiresAt;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    public void addItem(Product product, int quantity) {
        OrderItem item = new OrderItem(this, product, quantity);
        items.add(item);
        totalAmount = totalAmount.add(item.getSubtotal());
    }

    public void markPaid() { transit(OrderStatus.PENDING_PAYMENT, OrderStatus.PAID); }
    public void ship() { transit(OrderStatus.PAID, OrderStatus.SHIPPED); }
    public void complete() { transit(OrderStatus.SHIPPED, OrderStatus.COMPLETED); }

    public void cancel() { transit(OrderStatus.PENDING_PAYMENT, OrderStatus.CANCELLED); }

    public void requestRefund() {
        if (status != OrderStatus.PAID && status != OrderStatus.SHIPPED && status != OrderStatus.COMPLETED) {
            throw new ConflictException("当前订单状态不能申请退款: " + status);
        }
        status = OrderStatus.REFUND_REQUESTED;
        updatedAt = Instant.now();
    }

    public void refund() { transit(OrderStatus.REFUND_REQUESTED, OrderStatus.REFUNDED); }

    private void transit(OrderStatus expected, OrderStatus target) {
        if (status != expected) {
            throw new ConflictException("订单状态应为 " + expected + "，当前为 " + status);
        }
        status = target;
        updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getOrderNo() { return orderNo; }
    public AppUser getUser() { return user; }
    public OrderStatus getStatus() { return status; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<OrderItem> getItems() { return List.copyOf(items); }
}
