package io.github.sh1iba.linktrimmer.core;

import java.net.URI;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

public final class LinkShortener {
    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final int CODE_LENGTH = 7;
    private static final Pattern CODE_PATTERN = Pattern.compile("[0-9A-Za-z]{" + CODE_LENGTH + "}");

    private final SecureRandom random = new SecureRandom();
    private final Map<String, URI> links = new HashMap<>();

    public String shorten(String url) {
        URI target = parseTarget(url);
        String code;
        do {
            code = generateCode();
        } while (links.putIfAbsent(code, target) != null);
        return code;
    }

    public Optional<URI> findTarget(String code) {
        return Optional.ofNullable(links.get(code));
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
}
