package io.github.sh1iba.linktrimmer.core;

import java.io.IOException;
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
    private final Map<String, Link> links = new LinkedHashMap<>();
    private final Set<String> issuedCodes = new HashSet<>();
    private final Set<UUID> users = new HashSet<>();
    private UUID activeUser;

    public String shorten(String url) {
        return shorten(url, DEFAULT_LIMIT);
    }

    public String shorten(String url, int limit) {
        requirePositiveLimit(limit);
        URI target = parseTarget(url);
        if (activeUser == null) {
            do {
                activeUser = UUID.randomUUID();
            } while (!users.add(activeUser));
        }
        String code;
        do {
            code = generateCode();
        } while (!issuedCodes.add(code));
        links.put(code, new Link(code, target, activeUser, limit, 0));
        return code;
    }

    public VisitResult visit(String code, Browser browser) throws IOException {
        Link link = links.get(code);
        if (link == null) {
            return VisitResult.NOT_FOUND;
        }
        if (link.isExhausted()) {
            return VisitResult.LIMIT_REACHED;
        }

        browser.open(link.target());
        Link updated = new Link(code, link.target(), link.owner(), link.limit(), link.visits() + 1);
        links.put(code, updated);
        return updated.isExhausted() ? VisitResult.LAST_VISIT : VisitResult.OPENED;
    }

    public Optional<UUID> activeUser() {
        return Optional.ofNullable(activeUser);
    }

    public void startNewProfile() {
        activeUser = null;
    }

    public void useProfile(UUID user) {
        if (!users.contains(user)) {
            throw new IllegalArgumentException("Профиль с таким UUID не найден.");
        }
        activeUser = user;
    }

    public List<Link> myLinks() {
        return links.values().stream().filter(link -> link.owner().equals(activeUser)).toList();
    }

    public void delete(String code) {
        Link link = requireOwnedLink(code);
        links.remove(link.code());
    }

    public Link changeLimit(String code, int limit) {
        requirePositiveLimit(limit);
        Link link = requireOwnedLink(code);
        Link updated = new Link(code, link.target(), link.owner(), limit, link.visits());
        links.put(code, updated);
        return updated;
    }

    private static void requirePositiveLimit(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("Лимит должен быть положительным целым числом.");
        }
    }

    private Link requireOwnedLink(String code) {
        Link link = links.get(code);
        if (link == null || !link.owner().equals(activeUser)) {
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
