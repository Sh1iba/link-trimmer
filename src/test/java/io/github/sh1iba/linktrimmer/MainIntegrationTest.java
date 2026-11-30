package io.github.sh1iba.linktrimmer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class MainIntegrationTest {
    @TempDir
    Path directory;

    @Test
    void expiresLinksAndNotifiesOwnerWhileConsoleWaitsForInput() throws Exception {
        Path config = Files.writeString(directory.resolve("config.properties"),
                "ttl.seconds=1\ncleanup.seconds=1\nvisits.default=2\nvisits.max=10\n");
        Path classes = Path.of(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process process = new ProcessBuilder(java, "-Dstdout.encoding=UTF-8", "-cp", classes.toString(),
                Main.class.getName(), config.toString(), directory.resolve("data").toString())
                .redirectErrorStream(true).start();

        try (var reader = process.inputReader(StandardCharsets.UTF_8);
             var writer = process.outputWriter(StandardCharsets.UTF_8);
             var executor = Executors.newSingleThreadExecutor()) {
            try {
                writer.write("shorten https://example.org\n");
                writer.flush();
                var expiration = executor.submit(() -> {
                    var transcript = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        transcript.append(line).append('\n');
                        if (line.contains("Уведомление владельца") && line.contains("истёк срок действия")) {
                            return line;
                        }
                    }
                    throw new AssertionError("Приложение завершилось без уведомления.\n" + transcript);
                });
                assertTrue(expiration.get(10, TimeUnit.SECONDS).contains("https://link-trimmer.local/"));
                assertTrue(process.isAlive());

                writer.write("exit\n");
                writer.flush();
                assertTrue(process.waitFor(5, TimeUnit.SECONDS));
                assertEquals(0, process.exitValue());
                assertFalse(Files.readString(directory.resolve("data/links.properties")).contains("example.org"));
            } finally {
                if (process.isAlive()) {
                    process.destroyForcibly();
                    process.waitFor();
                }
            }
        }
    }
}
