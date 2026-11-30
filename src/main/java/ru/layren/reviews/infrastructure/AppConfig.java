package ru.layren.reviews.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

public final class AppConfig {
    private final Properties values;

    private AppConfig(Properties values) {
        this.values = values;
    }

    public static AppConfig load() throws IOException {
        String configPath = environmentOrDefault("APP_CONFIG", "config/application.properties");
        Properties loaded = new Properties();
        try (InputStream input = Files.newInputStream(Paths.get(configPath))) {
            loaded.load(input);
        }
        return new AppConfig(loaded);
    }

    public String host() { return get("server.host", "SERVER_HOST"); }
    public int port() { return integer("server.port", "SERVER_PORT", 1, 65535); }
    public int backlog() { return integer("server.backlog", "SERVER_BACKLOG", 1, 10000); }
    public int workerCount() { return integer("server.worker-count", "SERVER_WORKER_COUNT", 1, 512); }
    public int maxRequestBytes() { return integer("server.max-request-bytes", "SERVER_MAX_REQUEST_BYTES", 1, 10000000); }
    public int maxTextLength() { return integer("review.max-text-length", "REVIEW_MAX_TEXT_LENGTH", 1, 1000000); }
    public int criticalMaxRating() { return integer("classification.critical-max-rating", "CRITICAL_MAX_RATING", 1, 5); }
    public Path modelPath() { return Paths.get(get("model.path", "MODEL_PATH")); }
    public String modelVersion() { return get("model.version", "MODEL_VERSION"); }
    public Path auditPath() { return Paths.get(get("audit.path", "AUDIT_PATH")); }
    public Path outboxPath() { return Paths.get(get("outbox.path", "OUTBOX_PATH")); }

    private String get(String propertyName, String environmentName) {
        String environmentValue = System.getenv(environmentName);
        if (environmentValue != null && !environmentValue.trim().isEmpty()) {
            return environmentValue.trim();
        }
        String value = values.getProperty(propertyName);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing configuration: " + propertyName);
        }
        return value.trim();
    }

    private int integer(String propertyName, String environmentName, int minimum, int maximum) {
        String raw = values.getProperty(propertyName);
        String environmentValue = System.getenv(environmentName);
        if (environmentValue != null && !environmentValue.trim().isEmpty()) {
            raw = environmentValue.trim();
        }
        if (raw == null || raw.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing configuration: " + propertyName);
        }
        int value;
        try {
            value = Integer.parseInt(raw.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid integer configuration: " + propertyName);
        }
        if (value < minimum || value > maximum) {
            throw new IllegalArgumentException("Configuration outside allowed range: " + propertyName);
        }
        return value;
    }

    private static String environmentOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.trim().isEmpty() ? defaultValue : value.trim();
    }
}
