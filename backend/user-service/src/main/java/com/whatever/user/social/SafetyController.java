package com.whatever.user.social;

import com.whatever.user.push.Notes;
import com.whatever.user.push.PushService;
import com.whatever.user.security.AuthUser;
import com.whatever.user.users.UserRepository;
import com.whatever.user.web.ApiException;
import com.whatever.user.web.RateLimiter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Types;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Blocare și raportare. Blocarea șterge prietenia (și cererile/invitațiile în așteptare dintre voi), deci mesajele
 * private, favorurile și invitațiile nu mai merg; profilul tău devine invizibil pentru cel blocat, iar mesajele lui din
 * comunitate dispar pentru tine. Rapoartele ajung în panoul administratorului.
 */
@RestController
@RequestMapping("/api")
public class SafetyController {
    private final JdbcTemplate db;
    private final UserRepository users;
    private final RateLimiter rateLimiter;
    private final PushService push;

    public SafetyController(JdbcTemplate db, UserRepository users, RateLimiter rateLimiter, PushService push) {
        this.db = db;
        this.users = users;
        this.rateLimiter = rateLimiter;
        this.push = push;
    }

    /** Utilizatorii blocați de mine (cei mai recenți primii). */
    @GetMapping("/blocks")
    public List<Map<String, Object>> blocks(@AuthenticationPrincipal AuthUser auth) {
        return db.queryForList("SELECT u.username, u.full_name, u.avatar_updated_at, b.created_at FROM user_blocks b "
                + "JOIN users u ON u.email = b.blocked_email WHERE b.blocker_email = ? ORDER BY b.created_at DESC", auth.email())
                .stream().map(row -> {
                    Map<String, Object> user = new LinkedHashMap<>();
                    user.put("username", row.get("username"));
                    user.put("fullName", row.get("full_name"));
                    user.put("avatarVersion", UserRepository.avatarVersion(row.get("avatar_updated_at")));
                    user.put("blockedAt", UserRepository.isoInstant(row.get("created_at")));
                    return user;
                }).toList();
    }

    @PostMapping("/blocks/{username}")
    @Transactional
    public Map<String, String> block(@AuthenticationPrincipal AuthUser auth, @PathVariable String username) {
        String me = auth.email();
        String other = emailOf(username);
        if (me.equals(other)) throw new ApiException(400, "Nu te poți bloca singur.");
        db.update("INSERT INTO user_blocks(blocker_email, blocked_email) VALUES (?, ?) ON CONFLICT DO NOTHING", me, other);
        db.update("DELETE FROM friends WHERE (user_email = ? AND friend_email = ?) OR (user_email = ? AND friend_email = ?)",
                me, other, other, me);
        // Invitațiile și cererile de participare încă fără răspuns, în oricare direcție.
        db.update("DELETE FROM task_participants p USING tasks t WHERE p.task_id = t.id AND p.status = 'INVITED' "
                + "AND ((t.owner_email = ? AND p.user_email = ?) OR (t.owner_email = ? AND p.user_email = ?))", me, other, other, me);
        db.update("DELETE FROM task_join_requests j USING tasks t WHERE j.task_id = t.id AND j.status = 'PENDING' "
                + "AND ((t.owner_email = ? AND j.user_email = ?) OR (t.owner_email = ? AND j.user_email = ?))", me, other, other, me);
        // Favorurile în desfășurare se anulează (fără prietenie nu mai pot fi făcute sau aprobate); datoriile nu se schimbă.
        db.update("UPDATE favors SET status = 'CANCELED', responded_at = COALESCE(responded_at, now()) "
                + "WHERE status IN ('REQUESTED', 'ACCEPTED', 'SUBMITTED') "
                + "AND ((requester_email = ? AND doer_email = ?) OR (requester_email = ? AND doer_email = ?))", me, other, other, me);
        return Map.of("status", FriendController.BLOCKED);
    }

    @DeleteMapping("/blocks/{username}")
    public Map<String, String> unblock(@AuthenticationPrincipal AuthUser auth, @PathVariable String username) {
        db.update("DELETE FROM user_blocks WHERE blocker_email = ? AND blocked_email = ?", auth.email(), emailOf(username));
        return Map.of("status", FriendController.NONE);
    }

    /**
     * Raportează un mesaj (pe care îl poți vedea și nu e al tău) sau un profil. Textul mesajului se copiază în raport.
     * Același lucru raportat din nou cât timp raportul e deschis nu face nimic.
     */
    @PostMapping("/reports")
    public Map<String, Object> report(@AuthenticationPrincipal AuthUser auth, @Valid @RequestBody ReportRequest request) {
        rateLimiter.check("reports:" + auth.email(), 20, Duration.ofHours(1));
        String me = auth.email();
        if (!"USER".equals(request.kind()) && request.messageId() == null) throw new ApiException(404, "Mesajul nu mai există.");
        List<Map<String, Object>> found = switch (request.kind()) {
            case "CHAT" -> db.queryForList("SELECT u.email AS author, c.message_text AS text FROM chat_messages c "
                    + "LEFT JOIN users u ON u.username = c.sender_username WHERE c.id = ? AND c.sender_role <> 'SYSTEM'",
                    request.messageId());
            case "DIRECT" -> db.queryForList("SELECT sender_email AS author, body AS text FROM direct_messages "
                    + "WHERE id = ? AND (sender_email = ? OR recipient_email = ?)", request.messageId(), me, me);
            case "TASK" -> db.queryForList("SELECT m.sender_email AS author, m.body AS text FROM task_messages m "
                    + "JOIN tasks t ON t.id = m.task_id WHERE m.id = ? AND (t.owner_email = ? OR EXISTS (SELECT 1 FROM "
                    + "task_participants p WHERE p.task_id = t.id AND p.user_email = ? AND p.status = 'ACCEPTED'))",
                    request.messageId(), me, me);
            default -> request.username() == null ? List.of()
                    : users.findByUsername(request.username().replaceFirst("^@", ""))
                            .map(user -> List.of(Map.<String, Object>of("author", user.get("email"))))
                            .orElse(List.of());
        };
        if (found.isEmpty()) {
            throw new ApiException(404, "USER".equals(request.kind()) ? "Utilizatorul nu există." : "Mesajul nu mai există.");
        }
        Object author = found.get(0).get("author");
        if (me.equals(author)) throw new ApiException(400, "Nu îți poți raporta propriile mesaje.");
        int added = db.update("INSERT INTO reports(reporter_email, reported_email, kind, message_id, message_text, reason) "
                        + "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                me, new SqlParameterValue(Types.VARCHAR, author), request.kind(),
                new SqlParameterValue(Types.BIGINT, "USER".equals(request.kind()) ? null : request.messageId()),
                new SqlParameterValue(Types.VARCHAR, found.get(0).get("text")), request.reason());
        if (added > 0) {
            // Rapoartele ajung la administrator indiferent de tipurile de notificări alese de el.
            push.notify(db.queryForList("SELECT email FROM users WHERE role = 'ADMIN' AND email <> ?", String.class, me), null,
                    Notes.report(usernameOf(me), author == null ? "?" : usernameOf(String.valueOf(author)), "USER".equals(request.kind())));
        }
        return Map.of("ok", true, "message", "Mulțumim! Administratorul va verifica raportul.");
    }

    private String usernameOf(String email) {
        return users.findByEmail(email).map(user -> String.valueOf(user.get("username"))).orElse("?");
    }

    private String emailOf(String username) {
        return String.valueOf(users.findByUsername(username.replaceFirst("^@", ""))
                .orElseThrow(() -> new ApiException(404, "Utilizatorul nu există.")).get("email"));
    }

    public record ReportRequest(
            @NotBlank(message = "Tip de raport necunoscut.")
            @Pattern(regexp = "CHAT|DIRECT|TASK|USER", message = "Tip de raport necunoscut.") String kind,
            Long messageId,
            String username,
            @NotBlank(message = "Alege un motiv.")
            @Pattern(regexp = "SPAM|HARASSMENT|INAPPROPRIATE|OTHER", message = "Alege un motiv.") String reason) {
    }
}
