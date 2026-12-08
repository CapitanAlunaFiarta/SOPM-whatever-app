package com.whatever.user.profile;

import com.whatever.user.security.AuthUser;
import com.whatever.user.users.UserRepository;
import com.whatever.user.web.ApiException;
import com.whatever.user.web.RateLimiter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Contul meu: descărcarea datelor (JSON) și ștergerea contului (cu parola). */
@RestController
@RequestMapping("/api/users/me")
public class AccountController {
    private final JdbcTemplate db;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final RateLimiter rateLimiter;

    public AccountController(JdbcTemplate db, UserRepository users, PasswordEncoder encoder, RateLimiter rateLimiter) {
        this.db = db;
        this.users = users;
        this.encoder = encoder;
        this.rateLimiter = rateLimiter;
    }

    /**
     * Tot ce am pus în aplicație, ca fișier JSON. Fără parolă, token-uri, chei, abonamente push sau poze
     * (poza de profil se descarcă din aplicație, pozele favorurilor rămân la cel care le-a cerut).
     */
    @GetMapping("/export")
    public ResponseEntity<Map<String, Object>> export(@AuthenticationPrincipal AuthUser auth) {
        rateLimiter.check("export:" + auth.email(), 5, Duration.ofHours(1));
        String me = auth.email();
        Map<String, Object> user = users.require(me);
        Map<String, Object> account = new LinkedHashMap<>(users.publicUser(user));
        account.put("createdAt", UserRepository.isoInstant(user.get("created_at")));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("exportedAt", Instant.now().toString());
        data.put("account", account);
        data.put("activities", db.queryForList("SELECT id, title, description, category, priority, status, "
                + "due_date::text AS \"dueDate\", is_recurring AS recurring, repeat_every AS \"repeatEvery\", "
                + "repeat_unit AS \"repeatUnit\", repeat_days AS \"repeatDays\", requires_location AS \"requiresLocation\", "
                + "latitude, longitude, "
                + "allowed_radius_meters AS \"radiusMeters\", requires_biometrics AS \"requiresBiometrics\", "
                + "shared_at::text AS \"sharedAt\", finished_at::text AS \"finishedAt\", canceled_at::text AS \"canceledAt\" "
                + "FROM tasks WHERE owner_email = ? ORDER BY id", me));
        data.put("activitySteps", db.queryForList("SELECT s.task_id AS \"activityId\", s.title, (s.done_at IS NOT NULL) AS done "
                + "FROM task_steps s JOIN tasks t ON t.id = s.task_id WHERE t.owner_email = ? ORDER BY s.task_id, s.position, s.id", me));
        data.put("challenges", db.queryForList("SELECT c.id, c.title, c.category, c.week_start::text AS \"weekStart\", m.status, "
                + "(c.owner_email = ?) AS \"createdByMe\" FROM challenge_members m JOIN challenges c ON c.id = m.challenge_id "
                + "WHERE m.user_email = ? ORDER BY c.week_start, c.id", me, me));
        data.put("completions", db.queryForList("SELECT task_id AS \"activityId\", category, completed_on::text AS \"completedOn\", "
                + "completed_at::text AS \"completedAt\", latitude, longitude FROM task_completions WHERE user_email = ? ORDER BY id", me));
        data.put("groupActivities", db.queryForList("SELECT t.id AS \"activityId\", t.title, p.status FROM task_participants p "
                + "JOIN tasks t ON t.id = p.task_id WHERE p.user_email = ? ORDER BY t.id", me));
        data.put("friends", db.queryForList("SELECT u.username, f.status, (f.user_email = ?) AS \"sentByMe\" FROM friends f "
                + "JOIN users u ON u.email = CASE WHEN f.user_email = ? THEN f.friend_email ELSE f.user_email END "
                + "WHERE f.user_email = ? OR f.friend_email = ? ORDER BY u.username", me, me, me, me));
        data.put("favors", db.queryForList("SELECT f.id, f.title, f.details, f.category, f.due_date::text AS \"dueDate\", f.status, "
                + "(f.requester_email = ?) AS \"askedByMe\", u.username AS \"with\", f.created_at::text AS \"createdAt\", "
                + "f.completed_at::text AS \"completedAt\" FROM favors f JOIN users u ON u.email = "
                + "CASE WHEN f.requester_email = ? THEN f.doer_email ELSE f.requester_email END "
                + "WHERE f.requester_email = ? OR f.doer_email = ? ORDER BY f.id", me, me, me, me));
        data.put("communityMessages", db.queryForList("SELECT id, message_text AS text, created_at::text AS \"createdAt\" "
                + "FROM chat_messages WHERE sender_username = ? ORDER BY id", user.get("username")));
        data.put("directMessages", db.queryForList("SELECT d.id, u.username AS \"with\", (d.sender_email = ?) AS \"sentByMe\", "
                + "d.body AS text, d.created_at::text AS \"createdAt\" FROM direct_messages d JOIN users u ON u.email = "
                + "CASE WHEN d.sender_email = ? THEN d.recipient_email ELSE d.sender_email END "
                + "WHERE d.sender_email = ? OR d.recipient_email = ? ORDER BY d.id", me, me, me, me));
        data.put("activityMessages", db.queryForList("SELECT id, task_id AS \"activityId\", body AS text, "
                + "created_at::text AS \"createdAt\" FROM task_messages WHERE sender_email = ? ORDER BY id", me));
        data.put("blocked", db.queryForList("SELECT u.username, b.created_at::text AS \"blockedAt\" FROM user_blocks b "
                + "JOIN users u ON u.email = b.blocked_email WHERE b.blocker_email = ? ORDER BY b.created_at", me));
        data.put("reports", db.queryForList("SELECT kind, reason, message_text AS text, created_at::text AS \"createdAt\", "
                + "(resolved_at IS NOT NULL) AS resolved FROM reports WHERE reporter_email = ? ORDER BY id", me));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"whatever-" + user.get("username") + ".json\"")
                .body(data);
    }

    /** Șterge definitiv contul, după ce confirmi cu parola. Administratorul nu își poate șterge contul. */
    @PostMapping("/delete")
    public Map<String, Object> delete(@AuthenticationPrincipal AuthUser auth, @Valid @RequestBody DeleteAccountRequest request) {
        rateLimiter.check("account-delete:" + auth.email(), 5, Duration.ofMinutes(10));
        Map<String, Object> user = users.require(auth.email());
        if (!encoder.matches(request.password(), String.valueOf(user.get("password_hash")))) {
            throw new ApiException(400, "Parola este incorectă.");
        }
        if ("ADMIN".equals(user.get("role"))) throw new ApiException(400, "Administratorul nu se poate șterge.");
        users.delete(auth.email());
        return Map.of("ok", true, "message", "Contul a fost șters.");
    }

    public record DeleteAccountRequest(@NotBlank(message = "Scrie parola ca să confirmi.") String password) {
    }
}
