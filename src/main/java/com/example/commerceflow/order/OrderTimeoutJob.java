package com.example.commerceflow.order;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OrderTimeoutJob {
    private final OrderService orders;

    public OrderTimeoutJob(OrderService orders) { this.orders = orders; }

    @Scheduled(fixedDelayString = "${commerceflow.order.timeout-scan-delay}")
    public void cancelExpiredOrders() {
        orders.cancelExpired();
    }
}
