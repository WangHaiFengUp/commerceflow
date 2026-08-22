package com.example.commerceflow.order;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.validation.annotation.Validated;

@RestController
@RequestMapping("/api/orders")
@SecurityRequirement(name = "bearerAuth")
@Validated
public class OrderController {
    private final OrderService service;

    public OrderController(OrderService service) { this.service = service; }

    @PostMapping
    public OrderView create(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") @Size(min = 8, max = 100) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {
        return service.create(jwt.getSubject(), idempotencyKey,
                request.items().stream().map(item -> new OrderService.OrderLineRequest(item.productId(), item.quantity())).toList());
    }

    @GetMapping
    public Page<OrderView> list(@AuthenticationPrincipal Jwt jwt, Pageable pageable) {
        return service.list(jwt.getSubject(), pageable);
    }

    @GetMapping("/{id}")
    public OrderView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.get(jwt.getSubject(), id);
    }

    @PostMapping("/{id}/complete")
    public OrderView complete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.complete(jwt.getSubject(), id);
    }

    @PostMapping("/{id}/refund")
    public OrderView requestRefund(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.requestRefund(jwt.getSubject(), id);
    }

    public record CreateOrderRequest(@NotEmpty @Size(max = 20) List<@Valid Item> items) {}
    public record Item(@NotNull Long productId, @Min(1) @Max(100) int quantity) {}
}
