package io.github.sh1iba.linktrimmer.cli;

import io.github.sh1iba.linktrimmer.core.LinkShortener;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.*;

class ConsoleAppTest {
    private static final String URL = "https://example.org/docs?lang=ru#intro";
    private static final String PREFIX = "https://link-trimmer.local/";
    private final LinkShortener links = new LinkShortener();
    private final List<URI> opened = new ArrayList<>();

    @Test
    void createsLinkAndDisplaysHelp() {
        String output = run(new ConsoleApp(links, opened::add), "help\nshorten " + URL + " 3\nlist\nexit");
        var link = links.myLinks().getFirst();
        assertTrue(output.contains("shorten <URL>"));
        assertTrue(output.contains(PREFIX + link.code()));
        assertTrue(output.contains("0/3"));
    }

    @Test
    void opensFullShortLinkAndBareCodeAndReportsLimit() {
        String code = links.shorten(URL, 2);
        String commands = String.join("\n", PREFIX + code, code, code, "exit");
        String output = run(new ConsoleApp(links, opened::add), commands);
        assertEquals(List.of(URI.create(URL), URI.create(URL)), opened);
        assertTrue(output.contains("Лимит переходов исчерпан."));
        assertTrue(output.contains("Ссылка недоступна"));
    }

    @Test
    void unknownCodeNeverOpensBrowser() {
        String output = run(new ConsoleApp(links, opened::add), "0000000\nexit");
        assertTrue(opened.isEmpty());
        assertTrue(output.contains("Короткая ссылка не найдена."));
    }

    @Test
    void reportsBrowserExceptionAndKeepsTheVisitAvailable() {
        String code = links.shorten(URL, 1);
        var app = new ConsoleApp(links, uri -> { throw new IOException("test failure"); });
        String output = run(app, code + "\nexit");
        assertTrue(output.contains("Не удалось открыть браузер"));
        assertEquals(0, links.myLinks().getFirst().visits());
    }

    @Test
    void profileCommandsEnforceOwnership() {
        String code = links.shorten(URL);
        var owner = links.activeUser().orElseThrow();
        String commands = String.join("\n", "new", URL, "delete " + code, "use " + owner,
                "limit " + code + " 2", "delete " + code, "exit");
        String output = run(new ConsoleApp(links, opened::add), commands);
        assertTrue(output.contains("Ссылка не найдена среди ваших ссылок."));
        assertTrue(output.contains("Лимит обновлён."));
        assertTrue(output.contains("Ссылка удалена."));
        assertTrue(links.myLinks().isEmpty());
    }

    private static String run(ConsoleApp app, String commands) {
        var buffer = new ByteArrayOutputStream();
        try (var input = new Scanner(commands); var output = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            app.run(input, output);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }
}
