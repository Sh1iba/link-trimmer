package io.github.sh1iba.linktrimmer.core;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface LinkStore {
    Snapshot load() throws IOException;

    void save(Snapshot snapshot) throws IOException;

    record Snapshot(Map<String, LinkShortener.Link> links, Set<String> issuedCodes, Set<UUID> users, UUID activeUser,
                    Set<String> expiredCodes, List<LinkShortener.Notice> notices) {
        public Snapshot {
            links = Collections.unmodifiableMap(new LinkedHashMap<>(links));
            issuedCodes = Set.copyOf(issuedCodes);
            users = Set.copyOf(users);
            expiredCodes = Set.copyOf(expiredCodes);
            notices = List.copyOf(notices);
        }

        public static Snapshot empty() {
            return new Snapshot(Map.of(), Set.of(), Set.of(), null, Set.of(), List.of());
        }
    }
}
