package com.demarket.common.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;
import java.util.UUID;

/** Writes security-relevant and administrative actions to {@code audit_logs} in the caller's transaction. */
@Service
public class AuditService {

    private final AuditLogRepository repository;
    private final ObjectMapper mapper;

    public AuditService(AuditLogRepository repository, ObjectMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    public void log(UUID actorId, String action, String entityType, Object entityId, Map<String, ?> metadata) {
        AuditLog entry = new AuditLog();
        entry.setActorId(actorId);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId == null ? null : entityId.toString());
        entry.setIpAddress(currentIp());
        if (metadata != null && !metadata.isEmpty()) {
            try {
                entry.setMetadata(mapper.writeValueAsString(metadata));
            } catch (JsonProcessingException e) {
                entry.setMetadata(metadata.toString());
            }
        }
        repository.save(entry);
    }

    public void log(UUID actorId, String action, String entityType, Object entityId) {
        log(actorId, action, entityType, entityId, null);
    }

    private static String currentIp() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            return sra.getRequest().getRemoteAddr();
        }
        return null;
    }
}
