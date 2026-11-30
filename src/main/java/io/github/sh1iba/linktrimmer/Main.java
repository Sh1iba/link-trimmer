package io.github.sh1iba.linktrimmer;

import io.github.sh1iba.linktrimmer.cli.ConsoleApp;
import io.github.sh1iba.linktrimmer.core.LinkShortener;
import io.github.sh1iba.linktrimmer.storage.PropertiesLinkStore;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Scanner;

import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.WRITE;

public class Main {
    public static void main(String[] args) {
        Path data = Path.of("data");
        try {
            run(data);
        } catch (IOException e) {
            System.err.println("Не удалось запустить приложение: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void run(Path data) throws IOException {
        Files.createDirectories(data);
        var charset = System.console() == null ? StandardCharsets.UTF_8 : System.console().charset();
        try (var channel = FileChannel.open(data.resolve("app.lock"), CREATE, WRITE);
             var lock = channel.tryLock();
             var input = new Scanner(System.in, charset)) {
            if (lock == null) {
                throw new IOException("Каталог данных уже используется другим экземпляром Link Trimmer.");
            }
            var store = new PropertiesLinkStore(data.resolve("links.properties"));
            new ConsoleApp(new LinkShortener(store), Main::browse).run(input, System.out);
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
