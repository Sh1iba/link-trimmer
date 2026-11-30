package io.github.sh1iba.linktrimmer.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class AppConfigTest {
    @TempDir
    Path directory;

    @Test
    void loadsLifetimeCleanupAndLimitsFromFile() throws IOException {
        Path file = writeConfig("ttl.seconds=3600\ncleanup.seconds=2\nvisits.default=5\nvisits.max=8\n");
        var config = AppConfig.load(file);
        assertEquals(Duration.ofHours(1), config.policy().lifetime());
        assertEquals(2, config.cleanupSeconds());
        assertEquals(5, config.policy().defaultLimit());
        assertEquals(8, config.policy().maxLimit());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "2147483648"})
    void rejectsInvalidLifetime(String value) throws IOException {
        Path file = writeConfig("ttl.seconds=" + value + "\ncleanup.seconds=2\nvisits.default=5\nvisits.max=8\n");
        assertThrows(IllegalArgumentException.class, () -> AppConfig.load(file));
    }

    @Test
    void rejectsDefaultLimitGreaterThanMaximum() throws IOException {
        Path file = writeConfig("ttl.seconds=3600\ncleanup.seconds=2\nvisits.default=9\nvisits.max=8\n");
        assertThrows(IllegalArgumentException.class, () -> AppConfig.load(file));
    }

    private Path writeConfig(String content) throws IOException {
        return Files.writeString(directory.resolve("config.properties"), content);
    }
}
