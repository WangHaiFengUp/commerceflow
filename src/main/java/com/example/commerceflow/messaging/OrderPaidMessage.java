package com.example.commerceflow.messaging;

import java.math.BigDecimal;
import java.util.UUID;

public record OrderPaidMessage(
        UUID eventId,
        UUID orderId,
        String orderNo,
        Long userId,
        BigDecimal amount) {}
