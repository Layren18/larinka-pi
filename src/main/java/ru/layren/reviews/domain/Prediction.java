package ru.layren.reviews.domain;

public final class Prediction {
    private final Sentiment sentiment;
    private final double score;
    private final String modelVersion;

    public Prediction(Sentiment sentiment, double score, String modelVersion) {
        if (sentiment == null || modelVersion == null || modelVersion.trim().isEmpty()) {
            throw new IllegalArgumentException("Prediction fields are required");
        }
        if (Double.isNaN(score) || score < 0.0 || score > 1.0) {
            throw new IllegalArgumentException("Prediction score must be in [0, 1]");
        }
        this.sentiment = sentiment;
        this.score = score;
        this.modelVersion = modelVersion;
    }

    public Sentiment sentiment() {
        return sentiment;
    }

    public double score() {
        return score;
    }

    public String modelVersion() {
        return modelVersion;
    }
}
