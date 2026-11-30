package io.github.sh1iba.linktrimmer;

import io.github.sh1iba.linktrimmer.cli.ConsoleApp;
import io.github.sh1iba.linktrimmer.config.AppConfig;
import io.github.sh1iba.linktrimmer.core.LinkShortener;
import io.github.sh1iba.linktrimmer.storage.PropertiesLinkStore;

import java.awt.Desktop;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Scanner;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.WRITE;

public class Main {
    public static void main(String[] args) {
        if (args.length > 2) {
            System.err.println("Запуск: Main [файл-конфигурации] [каталог-данных]");
            System.exit(2);
            return;
        }
        try {
            Path configFile = Path.of(args.length > 0 ? args[0] : "config.properties");
            Path data = Path.of(args.length > 1 ? args[1] : "data");
            run(AppConfig.load(configFile), data);
        } catch (IOException | UncheckedIOException | IllegalArgumentException e) {
            System.err.println("Не удалось запустить приложение: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void run(AppConfig config, Path data) throws IOException {
        Files.createDirectories(data);
        var charset = System.console() == null ? StandardCharsets.UTF_8 : System.console().charset();
        try (var channel = FileChannel.open(data.resolve("app.lock"), CREATE, WRITE);
             var lock = channel.tryLock();
             var input = new Scanner(System.in, charset)) {
            if (lock == null) {
                throw new IOException("Каталог данных уже используется другим экземпляром Link Trimmer.");
            }
            var store = new PropertiesLinkStore(data.resolve("links.properties"));
            var links = new LinkShortener(store, Clock.systemUTC(), config.policy());
            links.expire();
            try (var cleanup = Executors.newSingleThreadScheduledExecutor()) {
                cleanup.scheduleWithFixedDelay(() -> {
                    try {
                        links.expire();
                    } catch (UncheckedIOException e) {
                        System.err.println("Не удалось удалить просроченные ссылки: " + e.getMessage());
                    }
                }, config.cleanupSeconds(), config.cleanupSeconds(), TimeUnit.SECONDS);
                new ConsoleApp(links, Main::browse).run(input, System.out);
            }
        }
    }

    private static void browse(URI target) throws IOException {
        if (!Desktop.isDesktopSupported()) {
            throw new IOException("Графическая среда недоступна.");
        }
        Desktop desktop = Desktop.getDesktop();
        if (!desktop.isSupported(Desktop.Action.BROWSE)) {
            throw new IOException("Система не поддерживает запуск браузера.");
        }
        desktop.browse(target);
    }
}
