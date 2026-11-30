package ru.layren.reviews.domain.port;

import java.util.Map;

public interface QualityRoutingPort {
    void enqueue(Map<String, Object> safeEvent) throws Exception;
}
