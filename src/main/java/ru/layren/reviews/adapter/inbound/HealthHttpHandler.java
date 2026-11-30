package ru.layren.reviews.adapter.inbound;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import ru.layren.reviews.domain.port.SentimentModelPort;

public final class HealthHttpHandler implements HttpHandler {
    private final SentimentModelPort model;
    private final boolean readiness;

    public HealthHttpHandler(SentimentModelPort model, boolean readiness) {
        this.model = model;
        this.readiness = readiness;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        boolean available = !readiness || model.isAvailable();
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("status", available ? "ok" : "not_ready");
        byte[] bytes = JsonCodec.write(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(available ? 200 : 503, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
