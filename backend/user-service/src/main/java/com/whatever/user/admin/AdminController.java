package com.whatever.user.admin;

import com.whatever.user.auth.RefreshTokenService;
import com.whatever.user.security.AuthUser;
import com.whatever.user.security.BanList;
import com.whatever.user.users.UserRepository;
import com.whatever.user.web.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rutele /api/admin/** sunt accesibile doar rolului ADMIN (vezi SecurityConfig). */
@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final JdbcTemplate db;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final RefreshTokenService refreshTokens;
    private final BanList bans;
    static final int MAX_BAN_DAYS = 365;

    public AdminController(JdbcTemplate db, UserRepository users, PasswordEncoder encoder,
                           RefreshTokenService refreshTokens, BanList bans) {
        this.db = db;
        this.users = users;
        this.encoder = encoder;
        this.refreshTokens = refreshTokens;
        this.bans = bans;
    }

    @GetMapping("/users")
    public List<Map<String, Object>> list() {
        return db.queryForList("SELECT * FROM users ORDER BY id").stream().map(row -> {
            Map<String, Object> user = new LinkedHashMap<>(users.publicUser(row));
            user.put("createdAt", UserRepository.isoInstant(row.get("created_at")));
            return user;
        }).toList();
    }

    @PostMapping("/users/{email}/reset-freezes")
    public Map<String, Object> resetFreezes(@PathVariable String email) {
        int updated = db.update("UPDATE users SET streak_freezes_left = ?, freeze_month = ? WHERE email = ?",
                UserRepository.MONTHLY_FREEZES, Date.valueOf(users.today().withDayOfMonth(1)),
                UserRepository.normalizeEmail(email));
        return result(updated);
    }

    @PostMapping("/users/{email}/bonus-streak")
    public Map<String, Object> bonusStreak(@PathVariable String email) {
        Map<String, Object> user = users.findByEmail(email).orElseThrow(() -> new ApiException(404, "Utilizator negăsit."));
        LocalDate yesterday = users.today().minusDays(1);
        LocalDate last = UserRepository.localDate(user.get("last_streak_date"));
        LocalDate keepAlive = last != null && !last.isBefore(yesterday) ? last : yesterday;
        int streak = users.effectiveStreak(user) + 5;
        db.update("UPDATE users SET streak = ?, best_streak = GREATEST(best_streak, ?), last_streak_date = ? WHERE email = ?",
                streak, streak, Date.valueOf(keepAlive), user.get("email"));
        return Map.of("ok", true);
    }

    /** Moderare: scoate poza și descrierea de pe profilul cuiva (ex. o poză nepotrivită). */
    @PostMapping("/users/{email}/clear-profile")
    public Map<String, Object> clearProfile(@PathVariable String email) {
        String target = UserRepository.normalizeEmail(email);
        db.update("DELETE FROM user_avatars WHERE user_email = ?", target);
        return result(db.update("UPDATE users SET bio = '', avatar_updated_at = NULL WHERE email = ?", target));
    }

    @PostMapping("/users/{email}/password")
    public Map<String, Object> resetPassword(@PathVariable String email, @Valid @RequestBody AdminPasswordRequest request) {
        String target = UserRepository.normalizeEmail(email);
        int updated = db.update("UPDATE users SET password_hash = ? WHERE email = ?",
                encoder.encode(request.newPassword()), target);
        refreshTokens.revokeAll(target);
        return result(updated);
    }

    @DeleteMapping("/users/{email}")
    public Map<String, Object> delete(@AuthenticationPrincipal AuthUser auth, @PathVariable String email) {
        String target = UserRepository.normalizeEmail(email);
        if (target.equals(auth.email())) throw new ApiException(400, "Administratorul nu se poate șterge.");
        return result(users.delete(target));
    }

    /** Rapoartele deschise (cele mai vechi primele), cu textul raportat și dacă mesajul mai există. */
    @GetMapping("/reports")
    public List<Map<String, Object>> reports() {
        return db.queryForList("SELECT r.id, r.kind, r.reason, r.message_text, r.created_at, ru.username AS reporter, "
                + "tu.username AS reported, tu.email AS reported_email, CASE r.kind "
                + "  WHEN 'CHAT' THEN EXISTS (SELECT 1 FROM chat_messages c WHERE c.id = r.message_id) "
                + "  WHEN 'DIRECT' THEN EXISTS (SELECT 1 FROM direct_messages d WHERE d.id = r.message_id) "
                + "  WHEN 'TASK' THEN EXISTS (SELECT 1 FROM task_messages m WHERE m.id = r.message_id) ELSE false END AS message_exists "
                + "FROM reports r JOIN users ru ON ru.email = r.reporter_email LEFT JOIN users tu ON tu.email = r.reported_email "
                + "WHERE r.resolved_at IS NULL ORDER BY r.id LIMIT 200").stream().map(row -> {
                    Map<String, Object> report = new LinkedHashMap<>();
                    report.put("id", row.get("id"));
                    report.put("kind", row.get("kind"));
                    report.put("reason", row.get("reason"));
                    report.put("text", row.get("message_text"));
                    report.put("reporter", row.get("reporter"));
                    report.put("reported", row.get("reported"));
                    report.put("reportedEmail", row.get("reported_email"));
                    report.put("messageExists", row.get("message_exists"));
                    report.put("createdAt", UserRepository.isoInstant(row.get("created_at")));
                    return report;
                }).toList();
    }

    /**
     * Decizia la un raport, care închide și celelalte rapoarte deschise despre același mesaj sau profil:
     * INNOCENT (nu se întâmplă nimic, iar cel raportat nu află), PARTIAL (ban pe un număr de zile) sau TOTAL
     * (ban până îl scoate adminul). La cerere se șterge și mesajul raportat.
     */
    @PostMapping("/reports/{id}/resolve")
    @Transactional
    public Map<String, Object> resolveReport(@PathVariable long id, @Valid @RequestBody(required = false) ResolveRequest request) {
        ResolveRequest decision = request == null ? new ResolveRequest(null, null, null, null) : request;
        String verdict = decision.verdict() == null ? "INNOCENT" : decision.verdict();
        String note = decision.note() == null ? "" : decision.note().trim();
        List<Map<String, Object>> found = db.queryForList(
                "SELECT kind, message_id, reported_email FROM reports WHERE id = ? AND resolved_at IS NULL", id);
        if (found.isEmpty()) throw new ApiException(404, "Raportul nu există.");
        String kind = String.valueOf(found.get(0).get("kind"));
        Object messageId = found.get(0).get("message_id");
        Integer days = "PARTIAL".equals(verdict) ? decision.days() : null;
        if (!"INNOCENT".equals(verdict)) {
            if ("PARTIAL".equals(verdict) && (days == null || days < 1 || days > MAX_BAN_DAYS)) {
                throw new ApiException(400, "Alege numărul de zile de ban (1–365).");
            }
            if (note.isEmpty()) throw new ApiException(400, "Scrie motivul ban-ului.");
            Object reported = found.get(0).get("reported_email");
            Map<String, Object> target = reported == null ? null : users.findByEmail(String.valueOf(reported)).orElse(null);
            if (target == null) throw new ApiException(400, "Utilizatorul raportat nu mai există.");
            if ("ADMIN".equals(target.get("role"))) throw new ApiException(400, "Administratorul nu poate primi ban.");
            // Un ban activ mai lung (sau total) rămâne: o decizie nouă doar îl prelungește, nu îl scurtează.
            db.update("UPDATE users SET banned_at = now(), banned_until = now() + make_interval(days => CAST(? AS int)), "
                            + "ban_reason = ? WHERE email = ? AND NOT (banned_at IS NOT NULL AND (banned_until IS NULL "
                            + "OR (banned_until > now() AND CAST(? AS int) IS NOT NULL "
                            + "AND banned_until >= now() + make_interval(days => CAST(? AS int)))))",
                    new SqlParameterValue(Types.INTEGER, days), note, target.get("email"),
                    new SqlParameterValue(Types.INTEGER, days), new SqlParameterValue(Types.INTEGER, days));
        }
        if (Boolean.TRUE.equals(decision.deleteMessage()) && messageId != null) {
            String table = switch (kind) {
                case "CHAT" -> "chat_messages";
                case "DIRECT" -> "direct_messages";
                default -> "task_messages";
            };
            db.update("DELETE FROM " + table + " WHERE id = ?", messageId);
        }
        db.update("UPDATE reports SET resolved_at = now(), verdict = ?, verdict_note = ?, ban_days = ? WHERE resolved_at IS NULL "
                        + "AND (id = ? OR (kind = ? AND " + (messageId == null ? "reported_email = ?))" : "message_id = ?))"),
                verdict, new SqlParameterValue(Types.VARCHAR, note.isEmpty() ? null : note), new SqlParameterValue(Types.INTEGER, days),
                id, kind, messageId == null ? found.get(0).get("reported_email") : messageId);
        if (!"INNOCENT".equals(verdict)) bans.refresh(true);
        return Map.of("ok", true);
    }

    /** Scoate ban-ul (parțial sau total) mai devreme. */
    @PostMapping("/users/{email}/unban")
    public Map<String, Object> unban(@PathVariable String email) {
        int updated = db.update("UPDATE users SET banned_at = NULL, banned_until = NULL, ban_reason = NULL WHERE email = ?",
                UserRepository.normalizeEmail(email));
        bans.refresh(true);
        return result(updated);
    }

    private static Map<String, Object> result(int updated) {
        if (updated == 0) throw new ApiException(404, "Utilizator negăsit.");
        return Map.of("ok", true);
    }

    public record ResolveRequest(
            @Pattern(regexp = "INNOCENT|PARTIAL|TOTAL", message = "Decizie necunoscută.") String verdict,
            Integer days,
            @Size(max = 500, message = "Motivul poate avea cel mult 500 de caractere.") String note,
            Boolean deleteMessage) {
    }

    public record AdminPasswordRequest(
            @NotBlank(message = "Parola nouă este obligatorie.")
            @Size(min = 12, max = 128, message = "Parola nouă trebuie să aibă cel puțin 12 caractere.") String newPassword) {
    }
}
