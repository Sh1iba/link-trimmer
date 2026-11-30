package io.github.sh1iba.linktrimmer.cli;

import io.github.sh1iba.linktrimmer.core.LinkShortener;

import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.util.Scanner;
import java.util.UUID;

public final class ConsoleApp {
    private static final String SHORT_URL_PREFIX = "https://link-trimmer.local/";

    private final LinkShortener shortener;
    private final Browser browser;

    public ConsoleApp(LinkShortener shortener, Browser browser) {
        this.shortener = shortener;
        this.browser = browser;
    }

    public void run(Scanner input, PrintStream output) {
        output.println("Введите длинный URL для сокращения или короткую ссылку для перехода. Справка: help.");
        while (input.hasNextLine()) {
            String line = input.nextLine().strip();
            if (line.equals("exit")) {
                return;
            }
            if (line.isEmpty()) {
                continue;
            }
            try {
                execute(line, output);
            } catch (IllegalArgumentException e) {
                output.println(e.getMessage());
            }
        }
    }

    private void execute(String line, PrintStream output) {
        String[] parts = line.split("\\s+", 2);
        switch (parts[0]) {
            case "help" -> output.println("""
                    <URL>                    Сократить адрес
                    <короткая ссылка / код>  Открыть адрес в браузере
                    whoami                   Показать UUID активного профиля
                    new                      Переключиться на новый профиль
                    use <UUID>               Вернуться к существующему профилю
                    list                     Показать свои ссылки
                    delete <ссылка / код>    Удалить свою ссылку
                    exit                     Выйти
                    """);
            case "whoami" -> showProfile(output);
            case "new" -> {
                shortener.startNewProfile();
                showProfile(output);
            }
            case "use" -> {
                shortener.useProfile(parseUser(argument(parts, "use <UUID>")));
                showProfile(output);
            }
            case "list" -> {
                var links = shortener.myLinks();
                if (links.isEmpty()) {
                    output.println("У вас пока нет ссылок.");
                }
                links.forEach(link -> output.println(SHORT_URL_PREFIX + link.code() + " → " + link.target()));
            }
            case "delete" -> {
                shortener.delete(extractCode(argument(parts, "delete <ссылка / код>")));
                output.println("Ссылка удалена.");
            }
            default -> {
                if (line.startsWith(SHORT_URL_PREFIX) || LinkShortener.isCode(line)) {
                    open(extractCode(line), output);
                } else {
                    boolean firstLink = shortener.activeUser().isEmpty();
                    output.println(SHORT_URL_PREFIX + shortener.shorten(line));
                    if (firstLink) {
                        showProfile(output);
                    }
                }
            }
        }
    }

    private void showProfile(PrintStream output) {
        output.println(shortener.activeUser().map(user -> "UUID профиля: " + user)
                .orElse("UUID появится после создания первой ссылки."));
    }

    private static String argument(String[] parts, String syntax) {
        if (parts.length != 2) {
            throw new IllegalArgumentException("Формат команды: " + syntax);
        }
        return parts[1];
    }

    private static UUID parseUser(String value) {
        try {
            UUID user = UUID.fromString(value);
            if (user.toString().equalsIgnoreCase(value)) {
                return user;
            }
        } catch (IllegalArgumentException ignored) {
            // Выводим подсказку с ожидаемым форматом.
        }
        throw new IllegalArgumentException("Введите полный UUID профиля.");
    }

    private static String extractCode(String reference) {
        return reference.startsWith(SHORT_URL_PREFIX) ? reference.substring(SHORT_URL_PREFIX.length()) : reference;
    }

    private void open(String code, PrintStream output) {
        var target = shortener.findTarget(code);
        if (target.isEmpty()) {
            output.println("Короткая ссылка не найдена.");
            return;
        }
        try {
            browser.open(target.get());
            output.println("Ссылка передана браузеру.");
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            output.println("Не удалось открыть браузер: " + e.getMessage());
        }
    }

    @FunctionalInterface
    public interface Browser {
        void open(URI target) throws IOException;
    }
}
