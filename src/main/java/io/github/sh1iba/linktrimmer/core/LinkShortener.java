package io.github.sh1iba.linktrimmer.core;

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
    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final int CODE_LENGTH = 7;
    private static final Pattern CODE_PATTERN = Pattern.compile("[0-9A-Za-z]{" + CODE_LENGTH + "}");

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Link> links = new LinkedHashMap<>();
    private final Set<String> issuedCodes = new HashSet<>();
    private final Set<UUID> users = new HashSet<>();
    private UUID activeUser;

    public String shorten(String url) {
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
        links.put(code, new Link(code, target, activeUser));
        return code;
    }

    public Optional<URI> findTarget(String code) {
        return Optional.ofNullable(links.get(code)).map(Link::target);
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

    public record Link(String code, URI target, UUID owner) {}
}
