package com.example.commerceflow.payment;

import com.example.commerceflow.order.CustomerOrder;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_events")
public class PaymentEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String gatewayEventId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private CustomerOrder order;
    private BigDecimal amount;
    private String result;
    private Instant createdAt;

    protected PaymentEvent() {}

    public PaymentEvent(String gatewayEventId, CustomerOrder order, BigDecimal amount, PaymentResult result) {
        this.gatewayEventId = gatewayEventId;
        this.order = order;
        this.amount = amount;
        this.result = result.name();
        this.createdAt = Instant.now();
    }

    public CustomerOrder getOrder() { return order; }

    public boolean matches(UUID orderId, BigDecimal callbackAmount, PaymentResult callbackResult) {
        return order.getId().equals(orderId)
                && amount.compareTo(callbackAmount) == 0
                && result.equals(callbackResult.name());
    }
}
