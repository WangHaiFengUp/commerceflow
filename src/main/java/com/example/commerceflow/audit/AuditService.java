package com.example.commerceflow.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
public class AuditService {
    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    public void record(String actor, String action, String resourceType, Object resourceId, String detail) {
        repository.save(new AuditLog(actor, action, resourceType, String.valueOf(resourceId), detail));
    }

    public Page<AuditLog> findAll(Pageable pageable) {
        return repository.findAll(pageable);
    }
}
