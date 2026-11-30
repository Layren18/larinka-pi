package ru.layren.reviews.application;

public final class ReviewClassificationRequest {
    private final String reviewText;
    private final Integer rating;

    public ReviewClassificationRequest(String reviewText, Integer rating) {
        this.reviewText = reviewText;
        this.rating = rating;
    }

    public String reviewText() {
        return reviewText;
    }

    public Integer rating() {
        return rating;
    }
}
