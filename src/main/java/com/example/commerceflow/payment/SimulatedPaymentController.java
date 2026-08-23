package com.example.commerceflow.payment;

import com.example.commerceflow.common.ApiException;
import com.example.commerceflow.order.OrderView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments/simulated")
public class SimulatedPaymentController {
    private final PaymentService service;
    private final byte[] callbackSecret;

    public SimulatedPaymentController(
            PaymentService service,
            @Value("${commerceflow.payment.callback-secret}") String callbackSecret) {
        this.service = service;
        this.callbackSecret = callbackSecret.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("/callback")
    public OrderView callback(
            @RequestHeader("X-Simulated-Payment-Secret") String suppliedSecret,
            @Valid @RequestBody CallbackRequest request) {
        if (!MessageDigest.isEqual(callbackSecret, suppliedSecret.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CALLBACK_SECRET", "模拟支付回调密钥错误");
        }
        return service.handle(request.gatewayEventId(), request.orderId(), request.amount(), request.result());
    }

    public record CallbackRequest(
            @NotBlank @Size(max = 100) String gatewayEventId,
            @NotNull UUID orderId,
            @NotNull @DecimalMin("0.01") BigDecimal amount,
            @NotNull PaymentResult result) {}
}
