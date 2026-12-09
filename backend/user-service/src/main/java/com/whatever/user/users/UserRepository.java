package com.whatever.user.users;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.whatever.user.security.BanList;
import com.whatever.user.web.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Acces la tabela users + forma publică a unui utilizator (fără hash-uri sau token-uri). */
@Repository
public class UserRepository {
    public static final int MONTHLY_FREEZES = 3;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate db;
    private final ZoneId zone;

    public UserRepository(JdbcTemplate db, @Value("${app.timezone}") String timezone) {
        this.db = db;
        this.zone = ZoneId.of(timezone);
    }

    public static String normalizeEmail(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    public LocalDate today() {
        return LocalDate.now(zone);
    }

    public Optional<Map<String, Object>> findByEmail(String email) {
        List<Map<String, Object>> rows = db.queryForList("SELECT * FROM users WHERE email = ?", normalizeEmail(email));
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public Optional<Map<String, Object>> findByUsername(String username) {
        List<Map<String, Object>> rows = db.queryForList("SELECT * FROM users WHERE username = ?", username.trim());
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public Map<String, Object> require(String email) {
        return findByEmail(email).orElseThrow(() -> new ApiException(401, "Sesiune invalidă."));
    }

    public boolean hasBlocked(String blocker, String blocked) {
        return Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS (SELECT 1 FROM user_blocks WHERE blocker_email = ? "
                + "AND blocked_email = ?)", Boolean.class, blocker, blocked));
    }

    /**
     * Șterge contul cu tot ce ține de el. Tabelele legate de users se golesc singure (ON DELETE CASCADE); mesajele din
     * comunitate țin doar username-ul, așa că se șterg aici. Întoarce câte conturi s-au șters (0 sau 1).
     */
    @Transactional
    public int delete(String email) {
        findByEmail(email).ifPresent(user -> db.update("DELETE FROM chat_messages WHERE sender_username = ? AND sender_role <> 'SYSTEM'",
                user.get("username")));
        return db.update("DELETE FROM users WHERE email = ?", normalizeEmail(email));
    }

    /** Streak-ul afișat: dacă ultima zi cu activitate e mai veche decât ieri, streak-ul s-a rupt. */
    public int effectiveStreak(Map<String, Object> row) {
        LocalDate last = localDate(row.get("last_streak_date"));
        int streak = intValue(row.get("streak"));
        return last != null && !last.isBefore(today().minusDays(1)) ? streak : 0;
    }

    public int effectiveFreezes(Map<String, Object> row) {
        LocalDate month = localDate(row.get("freeze_month"));
        return today().withDayOfMonth(1).equals(month) ? intValue(row.get("streak_freezes_left")) : MONTHLY_FREEZES;
    }

    public Map<String, Object> publicUser(Map<String, Object> row) {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", row.get("id"));
        user.put("fullName", row.get("full_name"));
        user.put("username", row.get("username"));
        user.put("email", row.get("email"));
        user.put("role", row.get("role"));
        user.put("streak", effectiveStreak(row));
        user.put("points", intValue(row.get("points")));
        user.put("freezesLeft", effectiveFreezes(row));
        user.put("biometricEnabled", Boolean.TRUE.equals(row.get("biometric_enabled")));
        LocalDate last = localDate(row.get("last_streak_date"));
        user.put("lastActiveOn", last == null ? null : last.toString());
        user.put("bio", row.get("bio") == null ? "" : row.get("bio"));
        user.put("avatarVersion", avatarVersion(row.get("avatar_updated_at")));
        user.put("bestStreak", Math.max(intValue(row.get("best_streak")), effectiveStreak(row)));
        user.put("ban", activeBan(row));
        return user;
    }

    /** Ban-ul activ (motivul și perioada; fără dată de final = ban total) sau null. */
    static Map<String, Object> activeBan(Map<String, Object> row) {
        Instant since = instant(row.get("banned_at"));
        Instant until = instant(row.get("banned_until"));
        if (since == null || (until != null && !until.isAfter(Instant.now()))) return null;
        Map<String, Object> ban = new BanList.Ban(String.valueOf(row.get("ban_reason")), since, until).view();
        ban.put("evidence", evidence(row.get("ban_evidence")));
        return ban;
    }

    /** Dovezile salvate la ban (JSON din coloana jsonb; driverul îl dă ca PGobject, al cărui toString e textul). */
    static List<Object> evidence(Object json) {
        if (json == null) return List.of();
        try {
            return JSON.readValue(json.toString(), new TypeReference<List<Object>>() { });
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    static Instant instant(Object value) {
        if (value instanceof Timestamp timestamp) return timestamp.toInstant();
        if (value instanceof java.time.OffsetDateTime time) return time.toInstant();
        return value instanceof Instant time ? time : null;
    }

    /** Versiunea pozei de profil (momentul în care a fost pusă, în milisecunde); null = fără poză. */
    public static Long avatarVersion(Object value) {
        if (value instanceof Timestamp timestamp) return timestamp.getTime();
        if (value instanceof java.time.OffsetDateTime time) return time.toInstant().toEpochMilli();
        if (value instanceof java.time.Instant time) return time.toEpochMilli();
        return null;
    }

    public static LocalDate localDate(Object value) {
        if (value instanceof Date date) return date.toLocalDate();
        if (value instanceof LocalDate date) return date;
        if (value instanceof Timestamp timestamp) return timestamp.toLocalDateTime().toLocalDate();
        return null;
    }

    public static int intValue(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    public static String isoInstant(Object value) {
        if (value instanceof Timestamp timestamp) return timestamp.toInstant().toString();
        return value == null ? null : value.toString();
    }
}
