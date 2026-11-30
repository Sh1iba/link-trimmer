package io.github.sh1iba.linktrimmer.storage;

import io.github.sh1iba.linktrimmer.core.LinkShortener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

import static io.github.sh1iba.linktrimmer.core.LinkShortener.VisitResult.*;
import static org.junit.jupiter.api.Assertions.*;

class PropertiesLinkStoreTest {
    private static final String URL = "https://example.org/search?q=ссылки#раздел";
    @TempDir
    Path directory;

    @Test
    void restoresProfilesWithLinksAndVisitCounts() throws IOException {
        var store = new PropertiesLinkStore(directory.resolve("links.properties"));
        var first = new LinkShortener(store);
        String code = first.shorten(URL, 1);
        var owner = first.activeUser().orElseThrow();
        first.visit(code, target -> assertEquals(URI.create(URL), target));
        first.startNewProfile();
        first.shorten(URL, 3);
        var visitor = first.activeUser().orElseThrow();

        var restored = new LinkShortener(store);
        assertEquals(visitor, restored.activeUser().orElseThrow());
        assertThrows(IllegalArgumentException.class, () -> restored.delete(code));
        restored.useProfile(owner);
        assertEquals(code, restored.myLinks().getFirst().code());
        assertEquals(1, restored.myLinks().getFirst().visits());
        assertEquals(LIMIT_REACHED, restored.visit(code, target -> fail("Exhausted link opened")));
    }

    @Test
    void retainsDeletedCodeAndClearedActiveProfile() throws IOException {
        var store = new PropertiesLinkStore(directory.resolve("links.properties"));
        var links = new LinkShortener(store);
        String code = links.shorten(URL);
        var owner = links.activeUser().orElseThrow();
        links.delete(code);
        links.startNewProfile();

        var reopened = new LinkShortener(store);
        assertTrue(reopened.activeUser().isEmpty());
        reopened.useProfile(owner);
        assertTrue(reopened.myLinks().isEmpty());
        assertEquals(NOT_FOUND, reopened.visit(code, target -> fail("Deleted link opened")));
        assertTrue(store.load().issuedCodes().contains(code));
    }

    @Test
    void browserFailureRestoresTheCountInTheFile() throws IOException {
        var store = new PropertiesLinkStore(directory.resolve("links.properties"));
        var links = new LinkShortener(store);
        String code = links.shorten(URL, 1);
        assertThrows(IOException.class, () -> links.visit(code, target -> { throw new IOException("failed"); }));
        var reopened = new LinkShortener(store);
        assertEquals(0, reopened.myLinks().getFirst().visits());
        assertTrue(reopened.myNotices().isEmpty());
        assertEquals(LAST_VISIT, reopened.visit(code, target -> {}));
    }

    @Test
    void writeFailureLeavesStateUnchanged() throws IOException {
        var store = new PropertiesLinkStore(directory.resolve("missing/links.properties"));
        var links = new LinkShortener(store);
        assertThrows(UncheckedIOException.class, () -> links.shorten(URL));
        assertTrue(links.activeUser().isEmpty());
        assertTrue(links.myLinks().isEmpty());
    }

    @Test
    void rejectsAnUnsupportedFileWithoutOverwritingIt() throws IOException {
        Path file = directory.resolve("links.properties");
        Files.writeString(file, "version=999\n");
        var store = new PropertiesLinkStore(file);
        assertThrows(IOException.class, () -> new LinkShortener(store));
        assertEquals("version=999\n", Files.readString(file));
    }
}
