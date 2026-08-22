package com.example.commerceflow.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

@Component
class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {
    private final RestSecurityErrorWriter writer;

    RestAuthenticationEntryPoint(RestSecurityErrorWriter writer) {
        this.writer = writer;
    }

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authenticationException)
            throws IOException, ServletException {
        writer.write(request, response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", "需要有效的访问令牌");
    }
}
