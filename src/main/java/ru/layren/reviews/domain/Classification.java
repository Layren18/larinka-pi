package ru.layren.reviews.domain;

public enum Classification {
    CRITICAL("critical"),
    NORMAL("normal"),
    POSITIVE("positive"),
    UNCLASSIFIED("unclassified");

    private final String value;

    Classification(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }
}
