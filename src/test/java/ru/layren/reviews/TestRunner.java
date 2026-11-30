package ru.layren.reviews;

import ru.layren.reviews.adapter.inbound.ReviewHttpIntegrationTest;
import ru.layren.reviews.application.ClassifyReviewUseCaseTest;
import ru.layren.reviews.application.PiiRedactorTest;

public final class TestRunner {
    private TestRunner() { }

    public static void main(String[] args) throws Exception {
        PiiRedactorTest.run();
        System.out.println("PASS PiiRedactorTest");

        ClassifyReviewUseCaseTest.run();
        System.out.println("PASS ClassifyReviewUseCaseTest");

        ReviewHttpIntegrationTest.run();
        System.out.println("PASS ReviewHttpIntegrationTest");

        System.out.println("All tests passed.");
    }
}
