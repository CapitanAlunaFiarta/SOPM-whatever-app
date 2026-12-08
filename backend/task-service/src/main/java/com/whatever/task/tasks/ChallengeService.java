package com.whatever.task.tasks;

import com.whatever.task.push.Notes;
import com.whatever.task.push.PushService;
import com.whatever.task.security.AuthUser;
import com.whatever.task.web.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Types;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Provocări săptămânale între prieteni: cine termină mai multe activități (toate sau dintr-o categorie) de luni până
 * duminică (ora României). Organizatorul e membru din start, prietenii invitați acceptă sau refuză. După duminică
 * provocarea e încheiată, iar câștigă cine are cele mai multe (egalitate = mai mulți câștigători).
 */
@Service
public class ChallengeService {
    /** Cu tot cu organizator. */
    public static final int MAX_MEMBERS = 10;

    private final JdbcTemplate db;
    private final TaskService tasks;
    private final PushService push;

    public ChallengeService(JdbcTemplate db, TaskService tasks, PushService push) {
        this.db = db;
        this.tasks = tasks;
        this.push = push;
    }

    /** Provocările mele (și invitațiile) din săptămâna asta și din cea trecută, ca să se vadă câștigătorul. */
    public List<Map<String, Object>> list(AuthUser user) {
        LocalDate today = tasks.today();
        return db.queryForList("SELECT c.*, o.username AS owner_username, o.full_name AS owner_name, m.status AS my_status "
                        + "FROM challenges c JOIN users o ON o.email = c.owner_email "
                        + "JOIN challenge_members m ON m.challenge_id = c.id AND m.user_email = ? "
                        + "WHERE m.status <> 'DECLINED' AND c.week_start >= ? ORDER BY c.week_start DESC, c.id DESC",
                        user.email(), Date.valueOf(monday(today).minusWeeks(1)))
                .stream().map(row -> view(row, user, today)).toList();
    }

    @Transactional
    public Map<String, Object> create(AuthUser user, ChallengeController.ChallengeRequest request) {
        String category = request.category() == null || request.category().isBlank() ? null : TaskRules.category(request.category());
        List<String> invited = new ArrayList<>();
        for (String username : request.participants()) {
            List<String> found = db.queryForList("SELECT u.email FROM users u JOIN friends f ON f.status = 'ACCEPTED' "
                            + "AND ((f.user_email = ? AND f.friend_email = u.email) OR (f.friend_email = ? AND f.user_email = u.email)) "
                            + "WHERE u.username = ? LIMIT 1",
                    String.class, user.email(), user.email(), username == null ? "" : username.strip().replaceFirst("^@", ""));
            if (found.isEmpty()) throw new ApiException(400, "Poți provoca doar prieteni.");
            if (!invited.contains(found.get(0))) invited.add(found.get(0));
        }
        if (invited.isEmpty()) throw new ApiException(400, "Alege cel puțin un prieten.");
        if (invited.size() + 1 > MAX_MEMBERS) throw new ApiException(400, "O provocare poate avea cel mult 10 participanți.");
        String title = request.title().strip();
        Long id = db.queryForObject("INSERT INTO challenges(owner_email, title, category, week_start) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class, user.email(), title, new SqlParameterValue(Types.VARCHAR, category), Date.valueOf(monday(tasks.today())));
        db.update("INSERT INTO challenge_members(challenge_id, user_email, status) VALUES (?, ?, 'ACCEPTED')", id, user.email());
        for (String email : invited) db.update("INSERT INTO challenge_members(challenge_id, user_email) VALUES (?, ?)", id, email);
        push.notify(invited, PushService.Kind.INVITATIONS, Notes.challenge(tasks.nameOf(user.email()), title, id));
        return find(user, id);
    }

    /** Răspunsul la invitație (doar cât ține săptămâna provocării). */
    @Transactional
    public Map<String, Object> respond(AuthUser user, long id, boolean accept) {
        int updated = db.update("UPDATE challenge_members m SET status = ? FROM challenges c WHERE c.id = m.challenge_id "
                        + "AND m.challenge_id = ? AND m.user_email = ? AND m.status = 'INVITED' AND c.week_start >= ?",
                accept ? "ACCEPTED" : "DECLINED", id, user.email(), Date.valueOf(monday(tasks.today())));
        if (updated == 0) throw new ApiException(404, "Nu ai o invitație la această provocare.");
        return accept ? find(user, id) : Map.of("ok", true);
    }

    /** Organizatorul șterge provocarea; ceilalți ies din ea. */
    @Transactional
    public void leave(AuthUser user, long id) {
        if (db.update("DELETE FROM challenges WHERE id = ? AND owner_email = ?", id, user.email()) > 0) return;
        if (db.update("DELETE FROM challenge_members WHERE challenge_id = ? AND user_email = ?", id, user.email()) == 0) {
            throw new ApiException(404, "Provocarea nu există.");
        }
    }

    private Map<String, Object> find(AuthUser user, long id) {
        List<Map<String, Object>> rows = db.queryForList("SELECT c.*, o.username AS owner_username, o.full_name AS owner_name, "
                + "m.status AS my_status FROM challenges c JOIN users o ON o.email = c.owner_email "
                + "JOIN challenge_members m ON m.challenge_id = c.id AND m.user_email = ? WHERE c.id = ?", user.email(), id);
        if (rows.isEmpty()) throw new ApiException(404, "Provocarea nu există.");
        return view(rows.get(0), user, tasks.today());
    }

    private Map<String, Object> view(Map<String, Object> row, AuthUser user, LocalDate today) {
        LocalDate start = TaskService.localDate(row.get("week_start"));
        LocalDate end = start.plusDays(6);
        String category = row.get("category") == null ? null : String.valueOf(row.get("category"));
        // Punctajul: activitățile finalizate în săptămâna provocării (din categoria ei, dacă are una).
        List<Map<String, Object>> members = db.queryForList("SELECT u.username, u.full_name, u.avatar_updated_at, m.status, "
                        + "(SELECT count(*) FROM task_completions tc WHERE tc.user_email = m.user_email AND tc.completed_on >= ? "
                        + "AND tc.completed_on <= ?" + (category == null ? "" : " AND tc.category = ?") + ") AS score "
                        + "FROM challenge_members m JOIN users u ON u.email = m.user_email "
                        + "WHERE m.challenge_id = ? AND m.status <> 'DECLINED' ORDER BY m.status, score DESC, u.username",
                category == null ? new Object[]{Date.valueOf(start), Date.valueOf(end), row.get("id")}
                        : new Object[]{Date.valueOf(start), Date.valueOf(end), category, row.get("id")})
                .stream().map(member -> {
                    Map<String, Object> person = new LinkedHashMap<>();
                    person.put("username", member.get("username"));
                    person.put("fullName", member.get("full_name"));
                    person.put("avatarVersion", TaskService.avatarVersion(member.get("avatar_updated_at")));
                    person.put("status", member.get("status"));
                    person.put("score", TaskService.intValue(member.get("score")));
                    return person;
                }).toList();
        boolean finished = today.isAfter(end);
        int best = members.stream().filter(member -> "ACCEPTED".equals(member.get("status")))
                .mapToInt(member -> (Integer) member.get("score")).max().orElse(0);

        Map<String, Object> challenge = new LinkedHashMap<>();
        challenge.put("id", row.get("id"));
        challenge.put("title", row.get("title"));
        challenge.put("category", category);
        challenge.put("weekStart", start.toString());
        challenge.put("weekEnd", end.toString());
        challenge.put("finished", finished);
        challenge.put("ownerUsername", row.get("owner_username"));
        challenge.put("ownerName", row.get("owner_name"));
        challenge.put("myStatus", user.email().equals(row.get("owner_email")) ? "OWNER" : row.get("my_status"));
        challenge.put("members", members);
        // Câștigă cine are cele mai multe la final; fără nicio activitate nu câștigă nimeni.
        challenge.put("winners", finished && best > 0 ? members.stream()
                .filter(member -> "ACCEPTED".equals(member.get("status")) && (Integer) member.get("score") == best)
                .map(member -> member.get("username")).toList() : List.of());
        return challenge;
    }

    static LocalDate monday(LocalDate day) {
        return day.with(DayOfWeek.MONDAY);
    }
}
