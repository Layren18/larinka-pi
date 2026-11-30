package ru.layren.reviews.adapter.inbound;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import ru.layren.reviews.application.ClassifyReviewUseCase;
import ru.layren.reviews.application.ReviewClassificationRequest;
import ru.layren.reviews.application.ReviewClassificationResponse;
import ru.layren.reviews.domain.Prediction;

public final class ReviewHttpHandler implements HttpHandler {
    private static final Logger LOGGER = Logger.getLogger(ReviewHttpHandler.class.getName());
    private static final String ENDPOINT = "/v1/reviews/classifications";

    private final ClassifyReviewUseCase useCase;
    private final int maxTextLength;
    private final int maxRequestBytes;

    public ReviewHttpHandler(ClassifyReviewUseCase useCase, int maxTextLength, int maxRequestBytes) {
        this.useCase = useCase;
        this.maxTextLength = maxTextLength;
        this.maxRequestBytes = maxRequestBytes;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String traceId = newTraceId(exchange);
        try {
            if (!ENDPOINT.equals(exchange.getRequestURI().getPath())) {
                sendError(exchange, 404, "INVALID_REQUEST", traceId, "path_not_found");
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "POST");
                sendError(exchange, 405, "INVALID_REQUEST", traceId, "method_not_allowed");
                return;
            }
            String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            if (contentType == null || !contentType.toLowerCase(java.util.Locale.ROOT).startsWith("application/json")) {
                sendError(exchange, 400, "INVALID_REQUEST", traceId, "content_type_must_be_application_json");
                return;
            }

            byte[] body = readBounded(exchange.getRequestBody(), maxRequestBytes);
            Map<String, Object> input;
            try {
                input = JsonCodec.parseObject(new String(body, StandardCharsets.UTF_8));
            } catch (IllegalArgumentException exception) {
                sendError(exchange, 400, "INVALID_REQUEST", traceId, "malformed_json");
                return;
            }

            List<Map<String, String>> issues = validate(input);
            if (!issues.isEmpty()) {
                sendError(exchange, 400, "INVALID_REQUEST", traceId, issues);
                return;
            }

            String reviewText = (String) input.get("review_text");
            Integer rating = input.containsKey("rating")
                    ? ((BigDecimal) input.get("rating")).intValueExact() : null;
            ReviewClassificationResponse response = useCase.execute(
                    new ReviewClassificationRequest(reviewText, rating), traceId);
            sendJson(exchange, 200, responseMap(response));
        } catch (PayloadTooLargeException exception) {
            sendError(exchange, 400, "INVALID_REQUEST", traceId, "request_too_large");
        } catch (ClassifyReviewUseCase.RoutingFailedException exception) {
            sendError(exchange, 500, "INTERNAL_ERROR", traceId, "processing_failed");
        } catch (Exception exception) {
            LOGGER.log(Level.SEVERE, "INTERNAL_ERROR trace_id=" + traceId);
            sendError(exchange, 500, "INTERNAL_ERROR", traceId, "processing_failed");
        } finally {
            exchange.close();
        }
    }

    private List<Map<String, String>> validate(Map<String, Object> input) {
        List<Map<String, String>> issues = new ArrayList<Map<String, String>>();
        for (String field : input.keySet()) {
            if (!"review_text".equals(field) && !"rating".equals(field)) {
                issues.add(issue(field, "additional_property_not_allowed"));
            }
        }
        Object textValue = input.get("review_text");
        if (!(textValue instanceof String)) {
            issues.add(issue("review_text", "must_be_string"));
        } else {
            String text = (String) textValue;
            if (text.trim().isEmpty()) {
                issues.add(issue("review_text", "must_not_be_blank"));
            } else if (text.length() > maxTextLength) {
                issues.add(issue("review_text", "maximum_length_exceeded"));
            }
        }
        if (input.containsKey("rating")) {
            Object value = input.get("rating");
            if (!(value instanceof BigDecimal)) {
                issues.add(issue("rating", "must_be_integer_between_1_and_5"));
            } else {
                try {
                    int rating = ((BigDecimal) value).intValueExact();
                    if (rating < 1 || rating > 5) {
                        issues.add(issue("rating", "must_be_between_1_and_5"));
                    }
                } catch (ArithmeticException exception) {
                    issues.add(issue("rating", "must_be_integer_between_1_and_5"));
                }
            }
        }
        return issues;
    }

    private Map<String, String> issue(String field, String issue) {
        Map<String, String> item = new LinkedHashMap<String, String>();
        item.put("field", field);
        item.put("issue", issue);
        return item;
    }

    private Map<String, Object> responseMap(ReviewClassificationResponse response) {
        Prediction prediction = response.prediction();
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("trace_id", response.traceId());
        result.put("classification", response.classification().value());
        result.put("sentiment", prediction == null ? null : prediction.sentiment().value());
        result.put("score", prediction == null ? null : prediction.score());
        result.put("model_version", prediction == null ? null : prediction.modelVersion());
        result.put("rating_missing", response.ratingMissing());
        result.put("routing_status", response.routingStatus());
        result.put("processing_time_ms", response.processingTimeMs());
        return result;
    }

    private String newTraceId(HttpExchange exchange) {
        String value = exchange.getRequestHeaders().getFirst("X-Correlation-ID");
        if (value != null) {
            try {
                return UUID.fromString(value).toString();
            } catch (IllegalArgumentException ignored) {
                // Invalid correlation identifiers are replaced with a fresh UUID.
            }
        }
        return UUID.randomUUID().toString();
    }

    private byte[] readBounded(InputStream input, int limit) throws IOException, PayloadTooLargeException {
        try (InputStream source = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int total = 0;
            int count;
            while ((count = source.read(buffer)) != -1) {
                total += count;
                if (total > limit) throw new PayloadTooLargeException();
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    private void sendError(HttpExchange exchange, int status, String code, String traceId, String issue)
            throws IOException {
        sendError(exchange, status, code, traceId, Arrays.asList(issue(issue.startsWith("review_text")
                ? "review_text" : "request", issue)));
    }

    private void sendError(HttpExchange exchange, int status, String code, String traceId,
            List<Map<String, String>> issues) throws IOException {
        Map<String, Object> error = new LinkedHashMap<String, Object>();
        error.put("code", code);
        error.put("message", "Проверьте запрос и ограничения операции.");
        error.put("trace_id", traceId);
        error.put("details", issues);
        sendJson(exchange, status, error);
    }

    private void sendJson(HttpExchange exchange, int status, Map<String, Object> value) throws IOException {
        byte[] bytes = JsonCodec.write(value).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static final class PayloadTooLargeException extends Exception { }
}
