package ru.layren.reviews.domain;

public final class ModelUnavailableException extends Exception {
    public ModelUnavailableException() {
        super("MODEL_UNAVAILABLE");
    }
}
