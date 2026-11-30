package ru.layren.reviews.domain;

public enum Sentiment {
    NEGATIVE("negative"),
    POSITIVE("positive");

    private final String value;

    Sentiment(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }
}
