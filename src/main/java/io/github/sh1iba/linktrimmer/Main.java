package io.github.sh1iba.linktrimmer;

import io.github.sh1iba.linktrimmer.cli.ConsoleApp;
import io.github.sh1iba.linktrimmer.core.LinkShortener;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        var charset = System.console() == null ? StandardCharsets.UTF_8 : System.console().charset();
        try (var input = new Scanner(System.in, charset)) {
            new ConsoleApp(new LinkShortener(), Main::browse).run(input, System.out);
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
