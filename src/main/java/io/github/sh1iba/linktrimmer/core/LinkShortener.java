package io.github.sh1iba.linktrimmer.core;

import io.github.sh1iba.linktrimmer.core.LinkStore.Snapshot;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

public final class LinkShortener {
    private static final Policy DEFAULT_POLICY = new Policy(Duration.ofDays(1), 10, 1_000_000);
    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final int CODE_LENGTH = 7;
    private static final Pattern CODE_PATTERN = Pattern.compile("[0-9A-Za-z]{" + CODE_LENGTH + "}");

    private final SecureRandom random = new SecureRandom();
    private final LinkStore store;
    private final Clock clock;
    private final Policy policy;
    private Snapshot state;

    public LinkShortener() {
        store = null;
        clock = Clock.systemUTC();
        policy = DEFAULT_POLICY;
        state = Snapshot.empty();
    }

    public LinkShortener(LinkStore store) throws IOException {
        this(store, Clock.systemUTC(), DEFAULT_POLICY);
    }

    public LinkShortener(LinkStore store, Clock clock, Policy policy) throws IOException {
        this.store = store;
        this.clock = clock;
        this.policy = policy;
        state = store.load();
        if (state.links().values().stream().anyMatch(link -> link.expiresAt() == null)) {
            Instant deadline = clock.instant().plus(policy.lifetime());
            Map<String, Link> links = new LinkedHashMap<>(state.links());
            links.replaceAll((code, link) -> link.expiresAt() == null
                    ? new Link(code, link.target(), link.owner(), link.limit(), link.visits(), deadline) : link);
            state = snapshot(links, state.expiredCodes());
            store.save(state);
        }
    }

    public String shorten(String url) {
        return shorten(url, policy.defaultLimit());
    }

    public int defaultLimit() {
        return policy.defaultLimit();
    }

    public synchronized String shorten(String url, int limit) {
        requireValidLimit(limit);
        URI target = parseTarget(url);
        UUID owner = state.activeUser();
        Set<UUID> users = new HashSet<>(state.users());
        if (owner == null) {
            do {
                owner = UUID.randomUUID();
            } while (!users.add(owner));
        }
        Set<String> issuedCodes = new HashSet<>(state.issuedCodes());
        String code;
        do {
            code = generateCode();
        } while (!issuedCodes.add(code));
        Map<String, Link> links = new LinkedHashMap<>(state.links());
        links.put(code, new Link(code, target, owner, limit, 0, clock.instant().plus(policy.lifetime())));
        save(new Snapshot(links, issuedCodes, users, owner, state.expiredCodes(), state.notices()));
        return code;
    }

    public synchronized VisitResult visit(String code, Browser browser) throws IOException {
        expire();
        Link link = state.links().get(code);
        if (link == null) {
            return state.expiredCodes().contains(code) ? VisitResult.EXPIRED : VisitResult.NOT_FOUND;
        }
        if (link.isExhausted()) {
            return VisitResult.LIMIT_REACHED;
        }

        Snapshot previous = state;
        Link updated = link.withCounts(link.limit(), link.visits() + 1);
        replaceLink(link, updated);
        try {
            browser.open(link.target());
        } catch (IOException | RuntimeException browserFailure) {
            try {
                save(previous);
            } catch (UncheckedIOException storageFailure) {
                storageFailure.addSuppressed(browserFailure);
                throw storageFailure;
            }
            throw browserFailure;
        }
        return updated.isExhausted() ? VisitResult.LAST_VISIT : VisitResult.OPENED;
    }

    public synchronized Optional<UUID> activeUser() {
        return Optional.ofNullable(state.activeUser());
    }

    public synchronized void startNewProfile() {
        selectProfile(null);
    }

    public synchronized void useProfile(UUID user) {
        if (!state.users().contains(user)) {
            throw new IllegalArgumentException("Профиль с таким UUID не найден.");
        }
        selectProfile(user);
    }

    public synchronized List<Link> myLinks() {
        expire();
        return state.links().values().stream().filter(link -> link.owner().equals(state.activeUser())).toList();
    }

    public synchronized void delete(String code) {
        Link link = requireOwnedLink(code);
        Map<String, Link> links = new LinkedHashMap<>(state.links());
        links.remove(link.code());
        save(snapshot(links, state.expiredCodes()));
    }

    public synchronized Link changeLimit(String code, int limit) {
        requireValidLimit(limit);
        Link link = requireOwnedLink(code);
        Link updated = link.withCounts(limit, link.visits());
        replaceLink(link, updated);
        return updated;
    }

    public synchronized void expire() {
        Instant now = clock.instant();
        var expired = state.links().values().stream().filter(link -> !link.expiresAt().isAfter(now)).toList();
        if (expired.isEmpty()) {
            return;
        }
        Map<String, Link> links = new LinkedHashMap<>(state.links());
        Set<String> expiredCodes = new HashSet<>(state.expiredCodes());
        var notices = new ArrayList<>(state.notices());
        for (Link link : expired) {
            links.remove(link.code());
            expiredCodes.add(link.code());
            notices.add(notice(link, NoticeReason.EXPIRED));
        }
        save(new Snapshot(links, state.issuedCodes(), state.users(), state.activeUser(), expiredCodes, notices));
    }

    public synchronized List<Notice> myNotices() {
        expire();
        return state.notices().stream().filter(notice -> notice.owner().equals(state.activeUser())).toList();
    }

    private Notice notice(Link link, NoticeReason reason) {
        return new Notice(UUID.randomUUID(), link.owner(), link.code(), clock.instant(), reason);
    }

    private Snapshot snapshot(Map<String, Link> links, Set<String> expiredCodes) {
        return new Snapshot(links, state.issuedCodes(), state.users(), state.activeUser(), expiredCodes, state.notices());
    }

    private void selectProfile(UUID user) {
        save(new Snapshot(state.links(), state.issuedCodes(), state.users(), user, state.expiredCodes(), state.notices()));
    }

    private void replaceLink(Link previous, Link updated) {
        Map<String, Link> links = new LinkedHashMap<>(state.links());
        links.put(updated.code(), updated);
        List<Notice> notices = state.notices();
        if (!previous.isExhausted() && updated.isExhausted()) {
            notices = new ArrayList<>(notices);
            notices.add(notice(updated, NoticeReason.LIMIT_REACHED));
        }
        save(new Snapshot(links, state.issuedCodes(), state.users(), state.activeUser(), state.expiredCodes(), notices));
    }

    private void save(Snapshot next) {
        if (store != null) {
            try {
                store.save(next);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        state = next;
    }

    private void requireValidLimit(int limit) {
        if (limit < 1 || limit > policy.maxLimit()) {
            throw new IllegalArgumentException("Введите целый лимит от 1 до " + policy.maxLimit() + ".");
        }
    }

    private Link requireOwnedLink(String code) {
        expire();
        Link link = state.links().get(code);
        if (link == null || !link.owner().equals(state.activeUser())) {
            throw new IllegalArgumentException("Ссылка не найдена среди ваших ссылок.");
        }
        return link;
    }

    public static boolean isCode(String value) {
        return CODE_PATTERN.matcher(value).matches();
    }

    private String generateCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }

    private static URI parseTarget(String url) {
        String error = "Введите корректный URL, начинающийся с http:// или https://.";
        URI target;
        try {
            target = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(error, e);
        }

        String scheme = target.getScheme();
        if (target.getHost() == null || target.getPort() == 0 || target.getPort() > 65535
                || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException(error);
        }
        return target;
    }

    public record Link(String code, URI target, UUID owner, int limit, int visits, Instant expiresAt) {
        public boolean isExhausted() {
            return visits >= limit;
        }

        private Link withCounts(int limit, int visits) {
            return new Link(code, target, owner, limit, visits, expiresAt);
        }
    }

    public record Policy(Duration lifetime, int defaultLimit, int maxLimit) {
        public Policy {
            if (lifetime.isNegative() || lifetime.isZero() || defaultLimit < 1 || defaultLimit > maxLimit) {
                throw new IllegalArgumentException("Некорректные настройки срока действия или лимита.");
            }
        }
    }

    public enum VisitResult { NOT_FOUND, EXPIRED, LIMIT_REACHED, LAST_VISIT, OPENED }

    public record Notice(UUID id, UUID owner, String code, Instant time, NoticeReason reason) {}

    public enum NoticeReason { LIMIT_REACHED, EXPIRED }

    @FunctionalInterface
    public interface Browser {
        void open(URI target) throws IOException;
    }
}
