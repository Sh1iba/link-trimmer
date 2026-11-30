package io.github.sh1iba.linktrimmer.core;

import io.github.sh1iba.linktrimmer.core.LinkStore.Snapshot;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

public final class LinkShortener {
    public static final int DEFAULT_LIMIT = 10;
    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final int CODE_LENGTH = 7;
    private static final Pattern CODE_PATTERN = Pattern.compile("[0-9A-Za-z]{" + CODE_LENGTH + "}");

    private final SecureRandom random = new SecureRandom();
    private final LinkStore store;
    private Snapshot state;

    public LinkShortener() {
        store = null;
        state = Snapshot.empty();
    }

    public LinkShortener(LinkStore store) throws IOException {
        this.store = store;
        state = store.load();
    }

    public String shorten(String url) {
        return shorten(url, DEFAULT_LIMIT);
    }

    public String shorten(String url, int limit) {
        requirePositiveLimit(limit);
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
        links.put(code, new Link(code, target, owner, limit, 0));
        save(new Snapshot(links, issuedCodes, users, owner));
        return code;
    }

    public VisitResult visit(String code, Browser browser) throws IOException {
        Link link = state.links().get(code);
        if (link == null) {
            return VisitResult.NOT_FOUND;
        }
        if (link.isExhausted()) {
            return VisitResult.LIMIT_REACHED;
        }

        Snapshot previous = state;
        Link updated = new Link(code, link.target(), link.owner(), link.limit(), link.visits() + 1);
        replaceLink(updated);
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

    public Optional<UUID> activeUser() {
        return Optional.ofNullable(state.activeUser());
    }

    public void startNewProfile() {
        selectProfile(null);
    }

    public void useProfile(UUID user) {
        if (!state.users().contains(user)) {
            throw new IllegalArgumentException("Профиль с таким UUID не найден.");
        }
        selectProfile(user);
    }

    public List<Link> myLinks() {
        return state.links().values().stream().filter(link -> link.owner().equals(state.activeUser())).toList();
    }

    public void delete(String code) {
        Link link = requireOwnedLink(code);
        Map<String, Link> links = new LinkedHashMap<>(state.links());
        links.remove(link.code());
        save(new Snapshot(links, state.issuedCodes(), state.users(), state.activeUser()));
    }

    public Link changeLimit(String code, int limit) {
        requirePositiveLimit(limit);
        Link link = requireOwnedLink(code);
        Link updated = new Link(code, link.target(), link.owner(), limit, link.visits());
        replaceLink(updated);
        return updated;
    }

    private void selectProfile(UUID user) {
        save(new Snapshot(state.links(), state.issuedCodes(), state.users(), user));
    }

    private void replaceLink(Link updated) {
        Map<String, Link> links = new LinkedHashMap<>(state.links());
        links.put(updated.code(), updated);
        save(new Snapshot(links, state.issuedCodes(), state.users(), state.activeUser()));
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

    private static void requirePositiveLimit(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("Лимит должен быть положительным целым числом.");
        }
    }

    private Link requireOwnedLink(String code) {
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

    public record Link(String code, URI target, UUID owner, int limit, int visits) {
        public boolean isExhausted() {
            return visits >= limit;
        }
    }

    public enum VisitResult { NOT_FOUND, LIMIT_REACHED, LAST_VISIT, OPENED }

    @FunctionalInterface
    public interface Browser {
        void open(URI target) throws IOException;
    }
}
