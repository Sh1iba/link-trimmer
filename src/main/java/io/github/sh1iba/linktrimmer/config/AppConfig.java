package io.github.sh1iba.linktrimmer.config;

import io.github.sh1iba.linktrimmer.core.LinkShortener.Policy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Properties;

public record AppConfig(Policy policy, int cleanupSeconds) {
    public static AppConfig load(Path file) throws IOException {
        var properties = new Properties();
        try (var input = Files.newInputStream(file)) {
            properties.load(input);
        }
        var lifetime = Duration.ofSeconds(positive(properties, "ttl.seconds"));
        int defaultLimit = positive(properties, "visits.default");
        int maxLimit = positive(properties, "visits.max");
        if (defaultLimit > maxLimit) {
            throw new IllegalArgumentException("visits.default должен быть не больше visits.max.");
        }
        return new AppConfig(new Policy(lifetime, defaultLimit, maxLimit), positive(properties, "cleanup.seconds"));
    }

    private static int positive(Properties properties, String key) {
        try {
            int value = Integer.parseInt(properties.getProperty(key, "").strip());
            if (value > 0) {
                return value;
            }
        } catch (NumberFormatException ignored) {
            // Сообщение ниже содержит имя ошибочного параметра.
        }
        throw new IllegalArgumentException("Параметр " + key + " должен быть положительным целым числом.");
    }
}
