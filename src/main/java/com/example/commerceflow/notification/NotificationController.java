package com.example.commerceflow.notification;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
@SecurityRequirement(name = "bearerAuth")
public class NotificationController {
    private final NotificationRepository notifications;

    public NotificationController(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public Page<NotificationView> list(@AuthenticationPrincipal Jwt jwt, Pageable pageable) {
        Long userId = ((Number) jwt.getClaim("userId")).longValue();
        return notifications.findByUserIdOrderByCreatedAtDesc(userId, pageable).map(NotificationView::from);
    }

    public record NotificationView(Long id, String type, String content, Instant createdAt) {
        static NotificationView from(Notification notification) {
            return new NotificationView(
                    notification.getId(), notification.getType(), notification.getContent(), notification.getCreatedAt());
        }
    }
}
