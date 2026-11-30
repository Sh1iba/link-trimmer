package io.github.sh1iba.linktrimmer.cli;

import io.github.sh1iba.linktrimmer.core.LinkShortener;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.Scanner;
import java.util.Set;
import java.util.UUID;

public final class ConsoleApp {
    private static final String SHORT_URL_PREFIX = "https://link-trimmer.local/";

    private final LinkShortener shortener;
    private final LinkShortener.Browser browser;
    private final Set<UUID> displayedNotices = new HashSet<>();

    public ConsoleApp(LinkShortener shortener, LinkShortener.Browser browser) {
        this.shortener = shortener;
        this.browser = browser;
    }

    public void run(Scanner input, PrintStream output) {
        output.println("Введите длинный URL для сокращения или короткую ссылку для перехода. Справка: help.");
        showNewNotifications(output);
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
            } catch (UncheckedIOException e) {
                output.println("Не удалось сохранить данные: " + e.getCause().getMessage());
            } catch (IllegalArgumentException e) {
                output.println(e.getMessage());
            }
            showNewNotifications(output);
        }
    }

    public synchronized void showNewNotifications(PrintStream output) {
        try {
            for (var notice : shortener.myNotices()) {
                if (displayedNotices.add(notice.id())) {
                    output.println("Уведомление владельца: " + formatNotice(notice));
                }
            }
        } catch (UncheckedIOException e) {
            output.println("Не удалось проверить срок действия ссылок: " + e.getMessage());
        }
    }

    private synchronized void execute(String line, PrintStream output) {
        String[] parts = line.split("\\s+", 2);
        switch (parts[0]) {
            case "help" -> output.println("""
                    <URL>                    Сократить адрес с лимитом по умолчанию
                    shorten <URL> [лимит]    Сократить адрес с необязательным лимитом
                    <короткая ссылка / код>  Открыть адрес в браузере
                    whoami                   Показать UUID активного профиля
                    new                      Переключиться на новый профиль
                    use <UUID>               Вернуться к существующему профилю
                    list                     Показать свои ссылки
                    limit <ссылка> <число>   Изменить общий лимит своей ссылки
                    delete <ссылка / код>    Удалить свою ссылку
                    notices                  Показать историю уведомлений
                    exit                     Выйти

                    Пример: shorten https://example.org/docs 3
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
                for (var link : links) {
                    output.printf("%s%s → %s | переходы: %d/%d | до %s%s%n", SHORT_URL_PREFIX, link.code(),
                            link.target(), link.visits(), link.limit(), link.expiresAt(),
                            link.isExhausted() ? " | лимит исчерпан" : "");
                }
            }
            case "shorten" -> {
                String syntax = "shorten <URL> [лимит]";
                var arguments = argument(parts, syntax).split("\\s+");
                if (arguments.length > 2) {
                    throw new IllegalArgumentException("Формат команды: " + syntax);
                }
                int limit = arguments.length == 2 ? parseLimit(arguments[1]) : shortener.defaultLimit();
                shorten(arguments[0], limit, output);
            }
            case "limit" -> {
                var arguments = twoArguments(parts, "limit <ссылка / код> <лимит>");
                var link = shortener.changeLimit(extractCode(arguments[0]), parseLimit(arguments[1]));
                output.println(link.isExhausted() ? "Лимит обновлён. Ссылка недоступна." : "Лимит обновлён.");
            }
            case "delete" -> {
                shortener.delete(extractCode(argument(parts, "delete <ссылка / код>")));
                output.println("Ссылка удалена.");
            }
            case "notices" -> {
                var notices = shortener.myNotices();
                if (notices.isEmpty()) {
                    output.println("Уведомлений нет.");
                }
                notices.forEach(notice -> output.println(formatNotice(notice)));
            }
            default -> {
                if (line.startsWith(SHORT_URL_PREFIX) || LinkShortener.isCode(line)) {
                    open(extractCode(line), output);
                } else {
                    shorten(line, shortener.defaultLimit(), output);
                }
            }
        }
    }

    private static String formatNotice(LinkShortener.Notice notice) {
        String reason = switch (notice.reason()) {
            case EXPIRED -> "истёк срок действия";
            case LIMIT_REACHED -> "исчерпан лимит переходов";
        };
        return notice.time() + " | " + SHORT_URL_PREFIX + notice.code() + " | " + reason;
    }

    private void shorten(String url, int limit, PrintStream output) {
        boolean firstLink = shortener.activeUser().isEmpty();
        output.println(SHORT_URL_PREFIX + shortener.shorten(url, limit));
        if (firstLink) {
            showProfile(output);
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

    private static String[] twoArguments(String[] parts, String syntax) {
        String[] values = argument(parts, syntax).split("\\s+");
        if (values.length != 2) {
            throw new IllegalArgumentException("Формат команды: " + syntax);
        }
        return values;
    }

    private static int parseLimit(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Лимит должен быть положительным целым числом.", e);
        }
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
        try {
            output.println(switch (shortener.visit(code, browser)) {
                case NOT_FOUND -> "Короткая ссылка не найдена.";
                case EXPIRED -> "Ссылка недоступна: истёк срок действия.";
                case LIMIT_REACHED -> "Ссылка недоступна: лимит переходов исчерпан.";
                case LAST_VISIT -> "Ссылка передана браузеру. Лимит переходов исчерпан.";
                case OPENED -> "Ссылка передана браузеру.";
            });
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            output.println("Не удалось открыть браузер: " + e.getMessage());
        }
    }

}
