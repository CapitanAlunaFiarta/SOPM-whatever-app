package com.whatever.task.tasks;

import com.whatever.task.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Provocări săptămânale între prieteni (vezi ChallengeService). */
@RestController
@RequestMapping("/api/challenges")
public class ChallengeController {
    private final ChallengeService challenges;

    public ChallengeController(ChallengeService challenges) {
        this.challenges = challenges;
    }

    @GetMapping
    public List<Map<String, Object>> list(@AuthenticationPrincipal AuthUser user) {
        return challenges.list(user);
    }

    @PostMapping
    public Map<String, Object> create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ChallengeRequest request) {
        return challenges.create(user, request);
    }

    @PostMapping("/{id}/accept")
    public Map<String, Object> accept(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        return challenges.respond(user, id, true);
    }

    @PostMapping("/{id}/decline")
    public Map<String, Object> decline(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        return challenges.respond(user, id, false);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> leave(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        challenges.leave(user, id);
        return Map.of("ok", true);
    }

    public record ChallengeRequest(
            @NotBlank(message = "Dă un nume provocării.") @Size(max = 80, message = "Numele provocării poate avea cel mult 80 de caractere.") String title,
            /** SPORT, STUDY, CHORES, ENTERTAINMENT sau gol (toate activitățile). */
            String category,
            @NotNull(message = "Alege cel puțin un prieten.") @Size(max = 9, message = "O provocare poate avea cel mult 10 participanți.")
            List<@Size(max = 100) String> participants) {
    }
}
