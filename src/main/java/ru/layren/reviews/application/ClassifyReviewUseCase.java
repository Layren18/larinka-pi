package ru.layren.reviews.application;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import ru.layren.reviews.domain.Classification;
import ru.layren.reviews.domain.ModelUnavailableException;
import ru.layren.reviews.domain.Prediction;
import ru.layren.reviews.domain.Sentiment;
import ru.layren.reviews.domain.port.AuditLogPort;
import ru.layren.reviews.domain.port.QualityRoutingPort;
import ru.layren.reviews.domain.port.SentimentModelPort;

public final class ClassifyReviewUseCase {
    private static final Logger LOGGER = Logger.getLogger(ClassifyReviewUseCase.class.getName());

    private final SentimentModelPort model;
    private final AuditLogPort auditLog;
    private final QualityRoutingPort qualityRouting;
    private final PiiRedactor redactor;
    private final int criticalMaxRating;

    public ClassifyReviewUseCase(SentimentModelPort model, AuditLogPort auditLog,
            QualityRoutingPort qualityRouting, PiiRedactor redactor, int criticalMaxRating) {
        this.model = model;
        this.auditLog = auditLog;
        this.qualityRouting = qualityRouting;
        this.redactor = redactor;
        this.criticalMaxRating = criticalMaxRating;
    }

    public ReviewClassificationResponse execute(ReviewClassificationRequest request, String traceId)
            throws RoutingFailedException {
        long startedAt = System.nanoTime();
        boolean ratingMissing = request.rating() == null;
        Prediction prediction;
        Classification classification;
        String routingStatus = "not_required";
        String errorCode = null;

        try {
            String safeText = redactor.redact(request.reviewText());
            prediction = model.predict(safeText);
            classification = classify(prediction.sentiment(), request.rating());
            if (classification == Classification.CRITICAL) {
                Map<String, Object> event = safeRoutingEvent(traceId, request.rating(), prediction);
                try {
                    qualityRouting.enqueue(event);
                    routingStatus = "queued";
                } catch (Exception exception) {
                    errorCode = "QUALITY_QUEUE_WRITE_FAILED";
                    appendAudit(safeAuditEvent(traceId, classification, prediction, ratingMissing,
                            "not_required", elapsedMillis(startedAt), errorCode));
                    LOGGER.log(Level.SEVERE, "QUALITY_QUEUE_WRITE_FAILED trace_id=" + traceId);
                    throw new RoutingFailedException();
                }
            }
        } catch (ModelUnavailableException exception) {
            prediction = null;
            classification = Classification.UNCLASSIFIED;
            errorCode = "MODEL_UNAVAILABLE";
            LOGGER.log(Level.WARNING, "MODEL_UNAVAILABLE trace_id=" + traceId);
        }

        long duration = elapsedMillis(startedAt);
        appendAudit(safeAuditEvent(traceId, classification, prediction, ratingMissing,
                routingStatus, duration, errorCode));
        return new ReviewClassificationResponse(traceId, classification, prediction,
                ratingMissing, routingStatus, duration);
    }

    private Classification classify(Sentiment sentiment, Integer rating) {
        if (sentiment == Sentiment.POSITIVE) {
            return Classification.POSITIVE;
        }
        if (rating != null && rating <= criticalMaxRating) {
            return Classification.CRITICAL;
        }
        return Classification.NORMAL;
    }

    private Map<String, Object> safeRoutingEvent(String traceId, Integer rating, Prediction prediction) {
        Map<String, Object> event = new LinkedHashMap<String, Object>();
        event.put("event_id", traceId);
        event.put("created_at", Instant.now().toString());
        event.put("rating", rating);
        event.put("sentiment", prediction.sentiment().value());
        event.put("score", prediction.score());
        event.put("model_version", prediction.modelVersion());
        return event;
    }

    private Map<String, Object> safeAuditEvent(String traceId, Classification classification,
            Prediction prediction, boolean ratingMissing, String routingStatus, long duration,
            String errorCode) {
        Map<String, Object> event = new LinkedHashMap<String, Object>();
        event.put("timestamp", Instant.now().toString());
        event.put("trace_id", traceId);
        event.put("classification", classification.value());
        event.put("sentiment", prediction == null ? null : prediction.sentiment().value());
        event.put("score", prediction == null ? null : prediction.score());
        event.put("model_version", prediction == null ? null : prediction.modelVersion());
        event.put("rating_missing", ratingMissing);
        event.put("routing_status", routingStatus);
        event.put("processing_time_ms", duration);
        event.put("error_code", errorCode);
        return event;
    }

    private void appendAudit(Map<String, Object> event) {
        try {
            auditLog.append(event);
        } catch (Exception exception) {
            LOGGER.log(Level.WARNING, "AUDIT_WRITE_FAILED trace_id=" + event.get("trace_id"));
        }
    }

    private long elapsedMillis(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000L;
    }

    public static final class RoutingFailedException extends Exception {
        public RoutingFailedException() {
            super("QUALITY_QUEUE_WRITE_FAILED");
        }
    }
}
