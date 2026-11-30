package ru.layren.reviews.adapter.inbound;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import ru.layren.reviews.TestAssertions;
import ru.layren.reviews.application.ClassifyReviewUseCase;
import ru.layren.reviews.application.PiiRedactor;
import ru.layren.reviews.domain.ModelUnavailableException;
import ru.layren.reviews.domain.Prediction;
import ru.layren.reviews.domain.Sentiment;
import ru.layren.reviews.domain.port.SentimentModelPort;
import ru.layren.reviews.adapter.outbound.FileAuditLogAdapter;
import ru.layren.reviews.adapter.outbound.FileQualityOutboxAdapter;

public final class ReviewHttpIntegrationTest {
    private static final String ENDPOINT = "/v1/reviews/classifications";

    private ReviewHttpIntegrationTest() { }

    public static void run() throws Exception {
        Path temporaryDirectory = Files.createTempDirectory("review-classifier-integration-");
        Path auditPath = temporaryDirectory.resolve("audit.jsonl");
        Path outboxPath = temporaryDirectory.resolve("outbox.jsonl");
        SentimentModelPort model = new FixedNegativeModel();
        ClassifyReviewUseCase useCase = new ClassifyReviewUseCase(
                model,
                new FileAuditLogAdapter(auditPath),
                new FileQualityOutboxAdapter(outboxPath),
                new PiiRedactor(),
                2);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 16);
        ExecutorService executor = Executors.newFixedThreadPool(4);
        server.setExecutor(executor);
        server.createContext(ENDPOINT, new ReviewHttpHandler(useCase, 10000, 20000));
        server.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + ENDPOINT);

            String firstReview = "Интеграционный отзыв 0, Иван, +7-999-123-45-67 mail@example.com";
            HttpResponse<String> firstResponse = send(client, endpoint, firstReview);
            TestAssertions.assertEquals(Integer.valueOf(200), Integer.valueOf(firstResponse.statusCode()), "Valid POST should return HTTP 200");
            Map<String, Object> responseBody = JsonCodec.parseObject(firstResponse.body());
            TestAssertions.assertEquals("critical", responseBody.get("classification"), "Response should classify the review");
            TestAssertions.assertEquals("negative", responseBody.get("sentiment"), "Response should expose sentiment");
            TestAssertions.assertEquals("queued", responseBody.get("routing_status"), "Critical review should be queued");

            HttpRequest invalidRequest = HttpRequest.newBuilder(endpoint)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{invalid json", StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> invalidResponse = client.send(invalidRequest, HttpResponse.BodyHandlers.ofString());
            TestAssertions.assertEquals(Integer.valueOf(400), Integer.valueOf(invalidResponse.statusCode()),
                    "Malformed JSON should return HTTP 400");

            int concurrentRequests = 4;
            List<CompletableFuture<HttpResponse<String>>> futures = new ArrayList<CompletableFuture<HttpResponse<String>>>();
            for (int index = 1; index <= concurrentRequests; index++) {
                HttpRequest request = request(endpoint, "Интеграционный отзыв " + index);
                futures.add(client.sendAsync(request, HttpResponse.BodyHandlers.ofString()));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture<?>[0])).join();
            for (CompletableFuture<HttpResponse<String>> future : futures) {
                TestAssertions.assertEquals(Integer.valueOf(200), Integer.valueOf(future.join().statusCode()),
                        "Concurrent valid POST should return HTTP 200");
            }

            String audit = new String(Files.readAllBytes(auditPath), StandardCharsets.UTF_8);
            String outbox = new String(Files.readAllBytes(outboxPath), StandardCharsets.UTF_8);
            TestAssertions.assertNotContains(audit, "Интеграционный отзыв", "Audit must not contain raw review text");
            TestAssertions.assertNotContains(outbox, "Интеграционный отзыв", "Outbox must not contain raw review text");
            TestAssertions.assertNotContains(audit, "Иван", "Audit must not contain a raw name");
            TestAssertions.assertNotContains(outbox, "+7-999-123-45-67", "Outbox must not contain a raw phone");
            TestAssertions.assertNotContains(audit, "mail@example.com", "Audit must not contain a raw email");
            TestAssertions.assertEquals(Long.valueOf(concurrentRequests + 1L), Long.valueOf(countLines(auditPath)),
                    "Audit should append one line per accepted classification");
            TestAssertions.assertEquals(Long.valueOf(concurrentRequests + 1L), Long.valueOf(countLines(outboxPath)),
                    "Outbox should append one line per critical classification");
            assertJsonLinesHaveNoReviewText(auditPath);
            assertJsonLinesHaveNoReviewText(outboxPath);
        } finally {
            server.stop(0);
            executor.shutdownNow();
            deleteTemporaryDirectory(temporaryDirectory);
        }
    }

    private static HttpResponse<String> send(HttpClient client, URI endpoint, String reviewText) throws Exception {
        return client.send(request(endpoint, reviewText), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpRequest request(URI endpoint, String reviewText) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("review_text", reviewText);
        body.put("rating", Integer.valueOf(1));
        return HttpRequest.newBuilder(endpoint)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JsonCodec.write(body), StandardCharsets.UTF_8))
                .build();
    }

    private static long countLines(Path path) throws Exception {
        try (Stream<String> lines = Files.lines(path, StandardCharsets.UTF_8)) {
            return lines.count();
        }
    }

    private static void assertJsonLinesHaveNoReviewText(Path path) throws Exception {
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            Map<String, Object> event = JsonCodec.parseObject(line);
            TestAssertions.assertTrue(!event.containsKey("review_text"), "Persisted metadata must not include review_text");
        }
    }

    private static void deleteTemporaryDirectory(Path directory) throws Exception {
        try (Stream<Path> paths = Files.walk(directory)) {
            Path[] entries = paths.sorted((left, right) -> right.getNameCount() - left.getNameCount())
                    .toArray(Path[]::new);
            for (Path entry : entries) Files.deleteIfExists(entry);
        }
    }

    private static final class FixedNegativeModel implements SentimentModelPort {
        private final Prediction prediction = new Prediction(Sentiment.NEGATIVE, 0.91, "integration-test-model");

        @Override
        public Prediction predict(String sanitizedText) throws ModelUnavailableException {
            return prediction;
        }

        @Override
        public boolean isAvailable() {
            return true;
        }
    }
}
