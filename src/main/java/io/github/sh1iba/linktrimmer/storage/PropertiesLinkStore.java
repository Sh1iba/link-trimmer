package io.github.sh1iba.linktrimmer.storage;

import io.github.sh1iba.linktrimmer.core.LinkShortener;
import io.github.sh1iba.linktrimmer.core.LinkShortener.Link;
import io.github.sh1iba.linktrimmer.core.LinkShortener.Notice;
import io.github.sh1iba.linktrimmer.core.LinkShortener.NoticeReason;
import io.github.sh1iba.linktrimmer.core.LinkStore;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Properties;
import java.util.UUID;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

public final class PropertiesLinkStore implements LinkStore {
    private static final String VERSION = "2";
    private static final String USER = "user.";
    private static final String CODE = "code.";
    private static final String LINK = "link.";
    private static final String NOTICE = "notice.";
    private final Path file;

    public PropertiesLinkStore(Path file) {
        this.file = file.toAbsolutePath();
    }

    @Override
    public Snapshot load() throws IOException {
        if (Files.notExists(file)) {
            return Snapshot.empty();
        }

        var properties = new Properties();
        try (var input = Files.newInputStream(file)) {
            properties.load(input);
            String version = properties.getProperty("version");
            if (!VERSION.equals(version) && !"1".equals(version)) {
                throw new IllegalArgumentException("Неподдерживаемая версия формата.");
            }
            return decode(properties);
        } catch (IllegalArgumentException | DateTimeException e) {
            throw new IOException("Некорректное хранилище " + file + ": " + e.getMessage(), e);
        }
    }

    private static Snapshot decode(Properties properties) {
        var users = new HashSet<UUID>();
        var codes = new HashSet<String>();
        var expiredCodes = new HashSet<String>();
        var links = new LinkedHashMap<String, Link>();
        var notices = new ArrayList<Notice>();
        for (String key : properties.stringPropertyNames().stream().sorted().toList()) {
            if (key.startsWith(USER)) {
                users.add(UUID.fromString(key.substring(USER.length())));
            } else if (key.startsWith(CODE)) {
                String code = key.substring(CODE.length());
                if (!LinkShortener.isCode(code)) {
                    throw new IllegalArgumentException("Некорректный короткий код " + code);
                }
                codes.add(code);
                if ("expired".equals(properties.getProperty(key))) {
                    expiredCodes.add(code);
                }
            } else if (key.startsWith(LINK)) {
                String code = key.substring(LINK.length());
                links.put(code, decodeLink(code, properties.getProperty(key)));
            } else if (key.startsWith(NOTICE)) {
                notices.add(decodeNotice(key.substring(NOTICE.length()), properties.getProperty(key)));
            }
        }
        String active = properties.getProperty("activeUser");
        UUID activeUser = active == null ? null : UUID.fromString(active);
        if ((activeUser != null && !users.contains(activeUser)) || !codes.containsAll(links.keySet())
                || links.values().stream().anyMatch(link -> !users.contains(link.owner())
                        || expiredCodes.contains(link.code()))
                || notices.stream().anyMatch(notice -> !users.contains(notice.owner()) || !codes.contains(notice.code()))) {
            throw new IllegalArgumentException("В записях отсутствует профиль владельца или короткий код.");
        }
        notices.sort(Comparator.comparing(Notice::time).thenComparing(Notice::id));
        return new Snapshot(links, codes, users, activeUser, expiredCodes, notices);
    }

    private static Notice decodeNotice(String id, String value) {
        String[] fields = value.split("\t", -1);
        if (fields.length != 4) {
            throw new IllegalArgumentException("Некорректная запись уведомления " + id);
        }
        return new Notice(UUID.fromString(id), UUID.fromString(fields[0]), fields[1],
                Instant.parse(fields[2]), NoticeReason.valueOf(fields[3]));
    }

    private static Link decodeLink(String code, String value) {
        String[] fields = value.split("\t", -1);
        if (fields.length != 4 && fields.length != 5) {
            throw new IllegalArgumentException("Некорректная запись ссылки " + code);
        }
        URI target = URI.create(fields[1]);
        int limit = Integer.parseInt(fields[2]);
        int visits = Integer.parseInt(fields[3]);
        if (limit < 1 || visits < 0 || target.getHost() == null
                || !("http".equalsIgnoreCase(target.getScheme()) || "https".equalsIgnoreCase(target.getScheme()))) {
            throw new IllegalArgumentException("Некорректная запись ссылки " + code);
        }
        Instant expiresAt = fields.length == 5 ? Instant.parse(fields[4]) : null;
        return new Link(code, target, UUID.fromString(fields[0]), limit, visits, expiresAt);
    }

    @Override
    public void save(Snapshot snapshot) throws IOException {
        var properties = new Properties();
        properties.setProperty("version", VERSION);
        if (snapshot.activeUser() != null) {
            properties.setProperty("activeUser", snapshot.activeUser().toString());
        }
        snapshot.users().forEach(user -> properties.setProperty(USER + user, ""));
        snapshot.issuedCodes().forEach(code -> properties.setProperty(CODE + code,
                snapshot.expiredCodes().contains(code) ? "expired" : ""));
        snapshot.links().values().forEach(link -> properties.setProperty(LINK + link.code(),
                String.join("\t", link.owner().toString(), link.target().toString(),
                        Integer.toString(link.limit()), Integer.toString(link.visits()), link.expiresAt().toString())));
        snapshot.notices().forEach(notice -> properties.setProperty(NOTICE + notice.id(),
                String.join("\t", notice.owner().toString(), notice.code(), notice.time().toString(),
                        notice.reason().name())));

        Path temporary = Files.createTempFile(file.getParent(), "links-", ".tmp");
        try {
            try (var output = Files.newOutputStream(temporary)) {
                properties.store(output, "Link Trimmer");
            }
            Files.move(temporary, file, ATOMIC_MOVE, REPLACE_EXISTING);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupFailure) {
                e.addSuppressed(cleanupFailure);
            }
            throw e;
        }
    }
}
