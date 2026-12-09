package com.whatever.task.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Conturile cu ban activ, ținute în memorie: verificarea de la fiecare cerere nu costă o interogare.
 * Lista se recitește din baza de date cel mult o dată la app.bans.cache-ms (implicit 30 s); banurile le dă
 * și le scoate adminul din user-service, deci aici se văd cu cel mult atâta întârziere.
 */
@Component
public class BanList {
    /** until == null: ban total (până îl scoate adminul). */
    public record Ban(String reason, Instant since, Instant until) {
        /** Forma trimisă aplicației (aceeași ca în /users/me): motivul și perioada, ca ISO. */
        public Map<String, Object> view() {
            Map<String, Object> ban = new LinkedHashMap<>();
            ban.put("reason", reason);
            ban.put("since", since.toString());
            ban.put("until", until == null ? null : until.toString());
            return ban;
        }
    }

    private final JdbcTemplate db;
    private final long maxAgeMs;
    private volatile Map<String, Ban> bans = Map.of();
    private volatile long loadedAt;

    public BanList(JdbcTemplate db, @Value("${app.bans.cache-ms:30000}") long maxAgeMs) {
        this.db = db;
        this.maxAgeMs = maxAgeMs;
    }

    /** Ban-ul activ al contului, dacă are unul. */
    public Optional<Ban> active(String email) {
        if (System.currentTimeMillis() - loadedAt > maxAgeMs) refresh(false);
        Ban ban = bans.get(email);
        return ban != null && (ban.until() == null || ban.until().isAfter(Instant.now())) ? Optional.of(ban) : Optional.empty();
    }

    public synchronized void refresh(boolean force) {
        if (!force && System.currentTimeMillis() - loadedAt <= maxAgeMs) return;
        Map<String, Ban> next = new HashMap<>();
        db.query("SELECT email, ban_reason, banned_at, banned_until FROM users WHERE banned_at IS NOT NULL "
                + "AND (banned_until IS NULL OR banned_until > now())", (RowCallbackHandler) row -> {
                    Timestamp until = row.getTimestamp("banned_until");
                    next.put(row.getString("email"), new Ban(row.getString("ban_reason"),
                            row.getTimestamp("banned_at").toInstant(), until == null ? null : until.toInstant()));
                });
        bans = next;
        loadedAt = System.currentTimeMillis();
    }
}
