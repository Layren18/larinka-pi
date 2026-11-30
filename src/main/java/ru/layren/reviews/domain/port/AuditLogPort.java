package ru.layren.reviews.domain.port;

import java.util.Map;

public interface AuditLogPort {
    void append(Map<String, Object> safeMetadata) throws Exception;
}
