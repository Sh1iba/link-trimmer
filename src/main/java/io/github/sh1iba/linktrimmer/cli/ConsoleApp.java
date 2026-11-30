package io.github.sh1iba.linktrimmer.cli;

import io.github.sh1iba.linktrimmer.core.LinkShortener;

import java.io.PrintStream;
import java.util.Scanner;

public final class ConsoleApp {
    private static final String SHORT_URL_PREFIX = "https://link-trimmer.local/";

    private final LinkShortener shortener;

    public ConsoleApp(LinkShortener shortener) {
        this.shortener = shortener;
    }

    public void run(Scanner input, PrintStream output) {
        output.println("Введите URL для сокращения или exit для выхода.");
        while (input.hasNextLine()) {
            String line = input.nextLine().strip();
            if (line.equals("exit")) {
                return;
            }
            if (line.isEmpty()) {
                continue;
            }
            try {
                output.println(SHORT_URL_PREFIX + shortener.shorten(line));
            } catch (IllegalArgumentException e) {
                output.println(e.getMessage());
            }
        }
    }
}
