package io.github.sh1iba.linktrimmer.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import static io.github.sh1iba.linktrimmer.core.LinkShortener.VisitResult.*;
import static org.junit.jupiter.api.Assertions.*;

class LinkShortenerTest {
    private static final String URL = "https://example.org/docs?q=java#intro";
    private final LinkShortener links = new LinkShortener();

    @Test
    void assignsProfileOnFirstSuccessfulShortening() {
        assertTrue(links.activeUser().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> links.shorten(URL, 0));
        assertTrue(links.activeUser().isEmpty());
        links.shorten(URL);
        assertEquals(links.activeUser().orElseThrow(), links.myLinks().getFirst().owner());
    }

    @Test
    void differentProfilesGetUniqueCodesForTheSameAddress() {
        String first = links.shorten(URL);
        var owner = links.activeUser().orElseThrow();
        links.shorten(URL);
        assertEquals(2, links.myLinks().size());

        links.startNewProfile();
        String second = links.shorten(URL);
        assertNotEquals(first, second);
        assertNotEquals(owner, links.activeUser().orElseThrow());
        assertEquals(List.of(second), links.myLinks().stream().map(LinkShortener.Link::code).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"//example.org", "ftp://example.org", "https://exa mple.org", "https://example.org:65536"})
    void rejectsInvalidAddresses(String address) {
        assertThrows(IllegalArgumentException.class, () -> links.shorten(address));
        assertTrue(links.activeUser().isEmpty());
    }

    @Test
    void blocksFurtherVisitsAfterTheLastAllowedVisit() throws IOException {
        String code = links.shorten(URL, 2);
        var opened = new ArrayList<URI>();
        assertEquals(OPENED, links.visit(code, opened::add));
        assertEquals(LAST_VISIT, links.visit(code, opened::add));
        assertEquals(LIMIT_REACHED, links.visit(code, opened::add));
        assertEquals(List.of(URI.create(URL), URI.create(URL)), opened);
    }

    @Test
    void browserFailureDoesNotSpendAVisit() throws IOException {
        String code = links.shorten(URL, 1);
        assertThrows(IOException.class, () -> links.visit(code, uri -> { throw new IOException("offline"); }));
        assertEquals(0, links.myLinks().getFirst().visits());
        assertEquals(LAST_VISIT, links.visit(code, uri -> {}));
    }

    @Test
    void anotherProfileCanVisitButCannotEditOrDelete() throws IOException {
        String code = links.shorten(URL);
        var owner = links.activeUser().orElseThrow();
        links.startNewProfile();
        links.shorten(URL);
        assertEquals(OPENED, links.visit(code, uri -> {}));
        assertThrows(IllegalArgumentException.class, () -> links.changeLimit(code, 2));
        assertThrows(IllegalArgumentException.class, () -> links.delete(code));
        links.useProfile(owner);
        assertEquals(1, links.myLinks().getFirst().visits());
        links.delete(code);
        assertEquals(NOT_FOUND, links.visit(code, uri -> fail("Deleted link opened")));
    }

    @Test
    void editingALimitPreservesVisitsAndCanReopenTheLink() throws IOException {
        String code = links.shorten(URL, 1);
        links.visit(code, uri -> {});
        assertEquals(1, links.changeLimit(code, 2).visits());
        assertEquals(LAST_VISIT, links.visit(code, uri -> {}));
        links.changeLimit(code, 3);
        assertTrue(links.changeLimit(code, 1).isExhausted());
        assertEquals(3, links.myNotices().size());
        assertEquals(LIMIT_REACHED, links.visit(code, uri -> fail("Exhausted link opened")));
    }
}
