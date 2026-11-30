package io.github.sh1iba.linktrimmer.cli;

import io.github.sh1iba.linktrimmer.core.LinkShortener;

import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.util.Scanner;

public final class ConsoleApp {
    private static final String SHORT_URL_PREFIX = "https://link-trimmer.local/";

    private final LinkShortener shortener;
    private final Browser browser;

    public ConsoleApp(LinkShortener shortener, Browser browser) {
        this.shortener = shortener;
        this.browser = browser;
    }

    public void run(Scanner input, PrintStream output) {
        output.println("Введите длинный URL для сокращения, короткую ссылку или код для перехода, exit для выхода.");
        while (input.hasNextLine()) {
            String line = input.nextLine().strip();
            if (line.equals("exit")) {
                return;
            }
            if (line.isEmpty()) {
                continue;
            }
            try {
                if (line.startsWith(SHORT_URL_PREFIX)) {
                    open(line.substring(SHORT_URL_PREFIX.length()), output);
                } else if (LinkShortener.isCode(line)) {
                    open(line, output);
                } else {
                    output.println(SHORT_URL_PREFIX + shortener.shorten(line));
                }
            } catch (IllegalArgumentException e) {
                output.println(e.getMessage());
            }
        }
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
