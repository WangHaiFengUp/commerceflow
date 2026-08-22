package com.example.commerceflow.order;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/orders")
@SecurityRequirement(name = "bearerAuth")
public class AdminOrderController {
    private final OrderService service;

    public AdminOrderController(OrderService service) { this.service = service; }

    @PostMapping("/{id}/ship")
    public OrderView ship(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.ship(jwt.getSubject(), id);
    }

    @PostMapping("/{id}/refund/complete")
    public OrderView refund(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.refund(jwt.getSubject(), id);
    }
}
