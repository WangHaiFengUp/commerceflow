package com.example.commerceflow.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("commerceflow.jwt")
public record JwtProperties(String issuer, String secret, Duration ttl) {}
