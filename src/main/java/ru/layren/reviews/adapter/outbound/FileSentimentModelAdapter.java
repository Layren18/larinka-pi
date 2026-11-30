package ru.layren.reviews.adapter.outbound;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import ru.layren.reviews.domain.ModelUnavailableException;
import ru.layren.reviews.domain.Prediction;
import ru.layren.reviews.domain.Sentiment;
import ru.layren.reviews.domain.port.SentimentModelPort;

public final class FileSentimentModelAdapter implements SentimentModelPort {
    private static final Logger LOGGER = Logger.getLogger(FileSentimentModelAdapter.class.getName());
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{N}]+", Pattern.UNICODE_CHARACTER_CLASS);

    private final Map<String, Double> weights;
    private final String modelVersion;
    private final String loadErrorCode;

    public FileSentimentModelAdapter(Path modelPath, String modelVersion) {
        this.modelVersion = modelVersion;
        Map<String, Double> loadedWeights = Collections.emptyMap();
        String errorCode = null;
        try {
            loadedWeights = loadWeights(modelPath);
        } catch (IOException | IllegalArgumentException exception) {
            errorCode = "MODEL_LOAD_FAILED";
            LOGGER.log(Level.SEVERE, "MODEL_LOAD_FAILED; classification will use the unclassified fallback");
        }
        this.weights = loadedWeights;
        this.loadErrorCode = errorCode;
        if (errorCode == null) {
            LOGGER.log(Level.INFO, "MODEL_READY version=" + modelVersion);
        }
    }

    @Override
    public Prediction predict(String sanitizedText) throws ModelUnavailableException {
        if (loadErrorCode != null || weights.isEmpty()) {
            throw new ModelUnavailableException();
        }
        double rawScore = 0.0;
        Matcher matcher = TOKEN.matcher(sanitizedText.toLowerCase(java.util.Locale.ROOT));
        while (matcher.find()) {
            Double weight = weights.get(matcher.group());
            if (weight != null) {
                rawScore += weight.doubleValue();
            }
        }
        Sentiment sentiment = rawScore > 0.0 ? Sentiment.POSITIVE : Sentiment.NEGATIVE;
        double magnitude = Math.abs(rawScore);
        double confidence = 1.0 / (1.0 + Math.exp(-magnitude));
        return new Prediction(sentiment, confidence, modelVersion);
    }

    @Override
    public boolean isAvailable() {
        return loadErrorCode == null && !weights.isEmpty();
    }

    private Map<String, Double> loadWeights(Path modelPath) throws IOException {
        if (modelPath.getFileName() != null
                && (modelPath.getFileName().toString().endsWith(".bin")
                || modelPath.getFileName().toString().endsWith(".ser"))) {
            return loadSerializedWeights(modelPath);
        }
        Map<String, Double> loaded = new HashMap<String, Double>();
        try (BufferedReader reader = Files.newBufferedReader(modelPath, StandardCharsets.UTF_8)) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                int separator = trimmed.indexOf('=');
                if (separator <= 0 || separator == trimmed.length() - 1) {
                    throw new IllegalArgumentException("Invalid model row at line " + lineNumber);
                }
                String token = trimmed.substring(0, separator).trim().toLowerCase(java.util.Locale.ROOT);
                double weight;
                try {
                    weight = Double.parseDouble(trimmed.substring(separator + 1).trim());
                } catch (NumberFormatException exception) {
                    throw new IllegalArgumentException("Invalid model weight at line " + lineNumber);
                }
                if (token.isEmpty() || !Double.isFinite(weight)) {
                    throw new IllegalArgumentException("Invalid model row at line " + lineNumber);
                }
                loaded.put(token, weight);
            }
        }
        if (loaded.isEmpty()) {
            throw new IllegalArgumentException("Model must contain at least one weight");
        }
        return Collections.unmodifiableMap(loaded);
    }

    private Map<String, Double> loadSerializedWeights(Path modelPath) throws IOException {
        Object serialized;
        try (ObjectInputStream input = new ObjectInputStream(Files.newInputStream(modelPath))) {
            input.setObjectInputFilter(info -> {
                if (info.depth() > 3 || info.references() > 2_000_000L
                        || info.streamBytes() > 20_000_000L) {
                    return ObjectInputFilter.Status.REJECTED;
                }
                Class<?> type = info.serialClass();
                if (type == null) return ObjectInputFilter.Status.UNDECIDED;
                if (type == HashMap.class || type == String.class || type == Double.class
                        || type == Number.class || "[Ljava.util.Map$Entry;".equals(type.getName())
                        || "[Ljava.util.HashMap$Node;".equals(type.getName())) {
                    return ObjectInputFilter.Status.ALLOWED;
                }
                return ObjectInputFilter.Status.REJECTED;
            });
            try {
                serialized = input.readObject();
            } catch (ClassNotFoundException exception) {
                throw new IOException("Serialized model contains an unsupported class", exception);
            }
        }
        if (!(serialized instanceof Map)) {
            throw new IOException("Serialized model must be a map");
        }
        Map<?, ?> serializedMap = (Map<?, ?>) serialized;
        Map<String, Double> loaded = new HashMap<String, Double>();
        for (Entry<?, ?> entry : serializedMap.entrySet()) {
            if (!(entry.getKey() instanceof String) || !(entry.getValue() instanceof Number)) {
                throw new IOException("Serialized model entries must be String-to-number pairs");
            }
            String token = ((String) entry.getKey()).trim().toLowerCase(java.util.Locale.ROOT);
            double weight = ((Number) entry.getValue()).doubleValue();
            if (token.isEmpty() || !Double.isFinite(weight)) {
                throw new IOException("Serialized model contains an invalid weight");
            }
            loaded.put(token, weight);
        }
        if (loaded.isEmpty()) {
            throw new IOException("Serialized model must contain at least one weight");
        }
        return Collections.unmodifiableMap(loaded);
    }
}
