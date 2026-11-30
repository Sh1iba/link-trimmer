package io.github.sh1iba.linktrimmer.core;

import io.github.sh1iba.linktrimmer.storage.PropertiesLinkStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import static io.github.sh1iba.linktrimmer.core.LinkShortener.VisitResult.*;
import static org.junit.jupiter.api.Assertions.*;

class LinkExpirationTest {
    @TempDir
    Path directory;
    private final TestClock clock = new TestClock();

    @ParameterizedTest
    @ValueSource(ints = {1, 24})
    void expiresExactlyAtTheDeadlineAndRemovesTheTarget(int hours) throws IOException {
        var store = new PropertiesLinkStore(directory.resolve("links.properties"));
        Duration ttl = Duration.ofHours(hours);
        var links = new LinkShortener(store, clock, new LinkShortener.Policy(ttl, 3, 5));
        String code = links.shorten("https://example.org");
        assertEquals(3, links.myLinks().getFirst().limit());
        assertThrows(IllegalArgumentException.class, () -> links.changeLimit(code, 6));
        assertThrows(IllegalArgumentException.class, () -> links.shorten("https://example.org", 6));
        clock.now = clock.now.plus(ttl).minusNanos(1);
        assertEquals(OPENED, links.visit(code, target -> {}));
        clock.now = clock.now.plusNanos(1);
        links.expire();
        assertTrue(store.load().links().isEmpty());
        assertEquals(EXPIRED, links.visit(code, target -> fail("Expired link opened")));
        assertThrows(IllegalArgumentException.class, () -> links.changeLimit(code, 4));
    }

    @Test
    void aRestartKeepsTheOriginalDeadline() throws IOException {
        var store = new PropertiesLinkStore(directory.resolve("links.properties"));
        var initial = new LinkShortener(store, clock, new LinkShortener.Policy(Duration.ofHours(1), 3, 5));
        String code = initial.shorten("https://example.org");
        clock.now = clock.now.plus(Duration.ofHours(2));
        var restored = new LinkShortener(store, clock, new LinkShortener.Policy(Duration.ofDays(1), 3, 5));
        assertEquals(EXPIRED, restored.visit(code, target -> fail("Expired link opened")));
        assertTrue(store.load().expiredCodes().contains(code));
    }

    @Test
    void assignsConfiguredLifetimeToLinksFromTheOldFormat() throws IOException {
        Path file = directory.resolve("links.properties");
        var owner = UUID.randomUUID();
        Files.writeString(file, """
                version=1
                activeUser=%1$s
                user.%1$s=
                code.abcd123=
                link.abcd123=%1$s\thttps://example.org\t3\t1
                """.formatted(owner));
        var store = new PropertiesLinkStore(file);
        var policy = new LinkShortener.Policy(Duration.ofHours(1), 3, 5);
        var restored = new LinkShortener(store, clock, policy);
        assertEquals(clock.now.plus(Duration.ofHours(1)), store.load().links().get("abcd123").expiresAt());
        assertEquals(1, restored.myLinks().getFirst().visits());
    }

    @Test
    void expiryAndLimitNoticesArePrivateAndSurviveRestart() throws IOException {
        var store = new PropertiesLinkStore(directory.resolve("links.properties"));
        var policy = new LinkShortener.Policy(Duration.ofHours(1), 3, 5);
        var links = new LinkShortener(store, clock, policy);
        String code = links.shorten("https://example.org", 1);
        var owner = links.activeUser().orElseThrow();
        links.startNewProfile();
        links.shorten("https://example.org/visitor");
        assertEquals(LAST_VISIT, links.visit(code, target -> {}));
        assertEquals(LIMIT_REACHED, links.visit(code, target -> fail("Exhausted link opened")));
        assertTrue(links.myNotices().isEmpty());

        clock.now = clock.now.plus(policy.lifetime());
        links.expire();
        links.expire();
        var reopened = new LinkShortener(store, clock, policy);
        assertEquals(1, reopened.myNotices().size());
        reopened.useProfile(owner);
        var notices = reopened.myNotices();
        assertEquals(2, notices.size());
        assertTrue(notices.stream().allMatch(notice -> notice.code().equals(code)));
        assertEquals(LinkShortener.NoticeReason.LIMIT_REACHED, notices.getFirst().reason());
        assertEquals(LinkShortener.NoticeReason.EXPIRED, notices.getLast().reason());
    }

    private static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }
    }
}
