package ru.layren.reviews.application;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import ru.layren.reviews.TestAssertions;
import ru.layren.reviews.domain.Classification;
import ru.layren.reviews.domain.ModelUnavailableException;
import ru.layren.reviews.domain.Prediction;
import ru.layren.reviews.domain.Sentiment;
import ru.layren.reviews.domain.port.AuditLogPort;
import ru.layren.reviews.domain.port.QualityRoutingPort;
import ru.layren.reviews.domain.port.SentimentModelPort;

public final class ClassifyReviewUseCaseTest {
    private static final String TRACE_ID = "3a91b6e3-7227-47cf-9ce7-9f8da6bd68ad";

    private ClassifyReviewUseCaseTest() { }

    public static void run() throws Exception {
        testNegativeLowRatingIsCriticalAndQueued();
        testCriticalRatingBoundary();
        testNegativeHigherRatingIsNormal();
        testPositiveLowRatingIsNotCritical();
        testMissingRatingDoesNotRoute();
        testPiiIsRedactedBeforeModelCall();
        testUnavailableModelReturnsUnclassified();
        testOutboxFailureIsReported();
    }

    private static void testNegativeLowRatingIsCriticalAndQueued() throws Exception {
        FakeModel model = new FakeModel(new Prediction(Sentiment.NEGATIVE, 0.9, "test-model"));
        RecordingAudit audit = new RecordingAudit();
        RecordingQueue queue = new RecordingQueue();
        ClassifyReviewUseCase useCase = useCase(model, audit, queue);

        ReviewClassificationResponse response = useCase.execute(
                new ReviewClassificationRequest("сломался товар", Integer.valueOf(1)), TRACE_ID);

        TestAssertions.assertEquals(Classification.CRITICAL, response.classification(), "Low rating and negative sentiment");
        TestAssertions.assertEquals("queued", response.routingStatus(), "Critical review should be queued");
        TestAssertions.assertEquals(Integer.valueOf(1), Integer.valueOf(queue.events.size()), "One outbox event expected");
        TestAssertions.assertEquals(Integer.valueOf(1), Integer.valueOf(audit.events.size()), "One audit event expected");
        TestAssertions.assertNotContains(queue.events.get(0).toString(), "сломался товар", "Outbox must not contain review text");
        TestAssertions.assertNotContains(audit.events.get(0).toString(), "сломался товар", "Audit must not contain review text");
    }

    private static void testNegativeHigherRatingIsNormal() throws Exception {
        RecordingQueue queue = new RecordingQueue();
        ReviewClassificationResponse response = useCase(
                new FakeModel(new Prediction(Sentiment.NEGATIVE, 0.8, "test-model")),
                new RecordingAudit(), queue).execute(
                        new ReviewClassificationRequest("есть задержка", Integer.valueOf(3)), TRACE_ID);

        TestAssertions.assertEquals(Classification.NORMAL, response.classification(), "Rating above critical threshold should be normal");
        TestAssertions.assertEquals("not_required", response.routingStatus(), "Normal review should not be queued");
        TestAssertions.assertEquals(Integer.valueOf(0), Integer.valueOf(queue.events.size()), "No outbox event expected");
    }

    private static void testCriticalRatingBoundary() throws Exception {
        RecordingQueue queue = new RecordingQueue();
        ReviewClassificationResponse response = useCase(
                new FakeModel(new Prediction(Sentiment.NEGATIVE, 0.9, "test-model")),
                new RecordingAudit(), queue).execute(
                        new ReviewClassificationRequest("негативный отзыв", Integer.valueOf(2)), TRACE_ID);

        TestAssertions.assertEquals(Classification.CRITICAL, response.classification(), "Rating at the configured threshold should be critical");
        TestAssertions.assertEquals(Integer.valueOf(1), Integer.valueOf(queue.events.size()), "Boundary critical review should be queued");
    }

    private static void testPositiveLowRatingIsNotCritical() throws Exception {
        RecordingQueue queue = new RecordingQueue();
        ReviewClassificationResponse response = useCase(
                new FakeModel(new Prediction(Sentiment.POSITIVE, 0.85, "test-model")),
                new RecordingAudit(), queue).execute(
                        new ReviewClassificationRequest("всё отлично", Integer.valueOf(1)), TRACE_ID);

        TestAssertions.assertEquals(Classification.POSITIVE, response.classification(), "Positive sentiment should remain positive");
        TestAssertions.assertEquals(Integer.valueOf(0), Integer.valueOf(queue.events.size()), "Positive review should not be queued");
    }

    private static void testMissingRatingDoesNotRoute() throws Exception {
        RecordingQueue queue = new RecordingQueue();
        ReviewClassificationResponse response = useCase(
                new FakeModel(new Prediction(Sentiment.NEGATIVE, 0.75, "test-model")),
                new RecordingAudit(), queue).execute(
                        new ReviewClassificationRequest("доставка задержалась", null), TRACE_ID);

        TestAssertions.assertEquals(Classification.NORMAL, response.classification(), "Unrated negative review should not be critical");
        TestAssertions.assertTrue(response.ratingMissing(), "Response should mark the missing rating");
        TestAssertions.assertEquals(Integer.valueOf(0), Integer.valueOf(queue.events.size()), "Unrated review should not be queued");
    }

    private static void testPiiIsRedactedBeforeModelCall() throws Exception {
        FakeModel model = new FakeModel(new Prediction(Sentiment.NEGATIVE, 0.8, "test-model"));
        String rawText = "Свяжитесь с Иван, +7-999-123-45-67 или mail@example.com";

        useCase(model, new RecordingAudit(), new RecordingQueue()).execute(
                new ReviewClassificationRequest(rawText, Integer.valueOf(3)), TRACE_ID);

        TestAssertions.assertContains(model.receivedText, "<NAME>", "Model should receive a masked name");
        TestAssertions.assertContains(model.receivedText, "<PHONE>", "Model should receive a masked phone");
        TestAssertions.assertContains(model.receivedText, "<EMAIL>", "Model should receive a masked email");
        TestAssertions.assertNotContains(model.receivedText, "Иван", "Raw name must not reach the model");
        TestAssertions.assertNotContains(model.receivedText, "+7-999-123-45-67", "Raw phone must not reach the model");
        TestAssertions.assertNotContains(model.receivedText, "mail@example.com", "Raw email must not reach the model");
    }

    private static void testUnavailableModelReturnsUnclassified() throws Exception {
        FakeModel model = new FakeModel(null);
        model.unavailable = true;
        RecordingAudit audit = new RecordingAudit();
        RecordingQueue queue = new RecordingQueue();

        ReviewClassificationResponse response = useCase(model, audit, queue).execute(
                new ReviewClassificationRequest("текст отзыва", Integer.valueOf(1)), TRACE_ID);

        TestAssertions.assertEquals(Classification.UNCLASSIFIED, response.classification(), "Unavailable model should use fallback");
        TestAssertions.assertEquals(null, response.prediction(), "Fallback should not expose a prediction");
        TestAssertions.assertEquals("MODEL_UNAVAILABLE", audit.events.get(0).get("error_code"), "Fallback reason should be audited");
        TestAssertions.assertEquals(Integer.valueOf(0), Integer.valueOf(queue.events.size()), "Fallback should not route a ticket");
    }

    private static void testOutboxFailureIsReported() {
        QualityRoutingPort failingQueue = event -> { throw new IOException("simulated storage failure"); };
        RecordingAudit audit = new RecordingAudit();
        ClassifyReviewUseCase useCase = useCase(
                new FakeModel(new Prediction(Sentiment.NEGATIVE, 0.9, "test-model")), audit, failingQueue);

        TestAssertions.assertThrows(ClassifyReviewUseCase.RoutingFailedException.class,
                () -> useCase.execute(new ReviewClassificationRequest("сломался", Integer.valueOf(1)), TRACE_ID),
                "Outbox failure should be surfaced");
        TestAssertions.assertEquals("QUALITY_QUEUE_WRITE_FAILED", audit.events.get(0).get("error_code"),
                "Outbox failure code should be audited");
    }

    private static ClassifyReviewUseCase useCase(SentimentModelPort model, AuditLogPort audit,
            QualityRoutingPort queue) {
        return new ClassifyReviewUseCase(model, audit, queue, new PiiRedactor(), 2);
    }

    private static final class FakeModel implements SentimentModelPort {
        private final Prediction prediction;
        private boolean unavailable;
        private String receivedText;

        private FakeModel(Prediction prediction) {
            this.prediction = prediction;
        }

        @Override
        public Prediction predict(String sanitizedText) throws ModelUnavailableException {
            if (unavailable) throw new ModelUnavailableException();
            receivedText = sanitizedText;
            return prediction;
        }

        @Override
        public boolean isAvailable() {
            return !unavailable;
        }
    }

    private static final class RecordingAudit implements AuditLogPort {
        private final List<Map<String, Object>> events = new ArrayList<Map<String, Object>>();

        @Override
        public void append(Map<String, Object> safeMetadata) {
            events.add(new LinkedHashMap<String, Object>(safeMetadata));
        }
    }

    private static final class RecordingQueue implements QualityRoutingPort {
        private final List<Map<String, Object>> events = new ArrayList<Map<String, Object>>();

        @Override
        public void enqueue(Map<String, Object> safeEvent) {
            events.add(new LinkedHashMap<String, Object>(safeEvent));
        }
    }
}
