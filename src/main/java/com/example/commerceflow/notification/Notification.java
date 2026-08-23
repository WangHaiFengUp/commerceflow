package com.example.commerceflow.notification;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notifications")
public class Notification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID eventId;
    private Long userId;
    private String type;
    private String content;
    private Instant createdAt;

    protected Notification() {}

    public Long getId() { return id; }
    public UUID getEventId() { return eventId; }
    public Long getUserId() { return userId; }
    public String getType() { return type; }
    public String getContent() { return content; }
    public Instant getCreatedAt() { return createdAt; }
}
