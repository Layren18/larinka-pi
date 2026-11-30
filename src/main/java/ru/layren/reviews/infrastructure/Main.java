package ru.layren.reviews.infrastructure;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import ru.layren.reviews.adapter.inbound.HealthHttpHandler;
import ru.layren.reviews.adapter.inbound.ReviewHttpHandler;
import ru.layren.reviews.adapter.outbound.FileAuditLogAdapter;
import ru.layren.reviews.adapter.outbound.FileQualityOutboxAdapter;
import ru.layren.reviews.adapter.outbound.FileSentimentModelAdapter;
import ru.layren.reviews.application.ClassifyReviewUseCase;
import ru.layren.reviews.application.PiiRedactor;

public final class Main {
    private static final Logger LOGGER = Logger.getLogger(Main.class.getName());

    private Main() { }

    public static void main(String[] args) throws IOException {
        AppConfig config = AppConfig.load();
        FileSentimentModelAdapter model = new FileSentimentModelAdapter(config.modelPath(), config.modelVersion());
        FileAuditLogAdapter audit = new FileAuditLogAdapter(config.auditPath());
        FileQualityOutboxAdapter outbox = new FileQualityOutboxAdapter(config.outboxPath());
        ClassifyReviewUseCase useCase = new ClassifyReviewUseCase(
                model, audit, outbox, new PiiRedactor(), config.criticalMaxRating());

        HttpServer server = HttpServer.create(
                new InetSocketAddress(config.host(), config.port()), config.backlog());
        ExecutorService executor = Executors.newFixedThreadPool(config.workerCount());
        server.setExecutor(executor);
        server.createContext("/v1/reviews/classifications",
                new ReviewHttpHandler(useCase, config.maxTextLength(), config.maxRequestBytes()));
        server.createContext("/health/live", new HealthHttpHandler(model, false));
        server.createContext("/health/ready", new HealthHttpHandler(model, true));
        server.start();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(1);
            executor.shutdown();
        }, "review-classifier-shutdown"));
        LOGGER.log(Level.INFO, "HTTP_SERVER_STARTED host=" + config.host() + " port=" + config.port());
    }
}
