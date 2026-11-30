package ru.layren.reviews.domain.port;

import ru.layren.reviews.domain.ModelUnavailableException;
import ru.layren.reviews.domain.Prediction;

public interface SentimentModelPort {
    Prediction predict(String sanitizedText) throws ModelUnavailableException;

    boolean isAvailable();
}
