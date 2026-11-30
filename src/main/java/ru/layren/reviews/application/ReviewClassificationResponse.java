package ru.layren.reviews.application;

import ru.layren.reviews.domain.Classification;
import ru.layren.reviews.domain.Prediction;

public final class ReviewClassificationResponse {
    private final String traceId;
    private final Classification classification;
    private final Prediction prediction;
    private final boolean ratingMissing;
    private final String routingStatus;
    private final long processingTimeMs;

    public ReviewClassificationResponse(String traceId, Classification classification,
            Prediction prediction, boolean ratingMissing, String routingStatus, long processingTimeMs) {
        this.traceId = traceId;
        this.classification = classification;
        this.prediction = prediction;
        this.ratingMissing = ratingMissing;
        this.routingStatus = routingStatus;
        this.processingTimeMs = processingTimeMs;
    }

    public String traceId() { return traceId; }
    public Classification classification() { return classification; }
    public Prediction prediction() { return prediction; }
    public boolean ratingMissing() { return ratingMissing; }
    public String routingStatus() { return routingStatus; }
    public long processingTimeMs() { return processingTimeMs; }
}
