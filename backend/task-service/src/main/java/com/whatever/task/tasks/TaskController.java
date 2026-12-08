package com.whatever.task.tasks;

import com.whatever.task.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {
    private final TaskService tasks;
    private final JdbcTemplate db;

    public TaskController(TaskService tasks, JdbcTemplate db) {
        this.tasks = tasks;
        this.db = db;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "ok");
    }

    @GetMapping("/health/db")
    public Map<String, String> healthDb() {
        db.queryForObject("SELECT 1", Integer.class);
        return Map.of("status", "ok");
    }

    @GetMapping
    public List<Map<String, Object>> list(@AuthenticationPrincipal AuthUser user) {
        return tasks.list(user);
    }

    /** Chaturile activităților în care sunt membru, cu ultimul mesaj. */
    @GetMapping("/chats")
    public List<Map<String, Object>> chats(@AuthenticationPrincipal AuthUser user) {
        return tasks.chats(user);
    }

    /** Ce se vede în chatul comunității despre activitățile trimise acolo; ids = "12,15" (cel mult 50). */
    @GetMapping("/shared")
    public List<Map<String, Object>> shared(@AuthenticationPrincipal AuthUser user, @RequestParam(required = false) List<Long> ids) {
        return tasks.previews(user, ids);
    }

    /** Recap lunar pe categorii; month = "2026-11" (implicit luna curentă). */
    @GetMapping("/recap")
    public Map<String, Object> recap(@AuthenticationPrincipal AuthUser user, @RequestParam(required = false) String month) {
        return tasks.recap(user, month);
    }

    @PostMapping
    public Map<String, Object> create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody TaskRequest request) {
        return tasks.create(user, request);
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@AuthenticationPrincipal AuthUser user, @PathVariable long id,
                                      @Valid @RequestBody TaskRequest request) {
        return tasks.update(user, id, request);
    }

    @PostMapping("/{id}/cancel")
    public Map<String, Object> cancel(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        return tasks.cancel(user, id);
    }

    @PostMapping("/{id}/freeze")
    public Map<String, Object> freeze(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        return tasks.freeze(user, id);
    }

    @PostMapping("/{id}/verify-complete")
    public Map<String, Object> complete(@AuthenticationPrincipal AuthUser user, @PathVariable long id,
                                        @Valid @RequestBody CompletionRequest request) {
        return tasks.complete(user, id, request);
    }

    /** Invitatul acceptă: devine membru, vede chatul și își poate confirma partea. */
    @PostMapping("/{id}/accept")
    public Map<String, Object> accept(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        return tasks.respond(user, id, true);
    }

    @PostMapping("/{id}/decline")
    public Map<String, Object> decline(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        return tasks.respond(user, id, false);
    }

    /** Organizatorul trimite activitatea în chatul comunității, ca invitație deschisă. */
    @PostMapping("/{id}/share")
    public Map<String, Object> share(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        return tasks.share(user, id);
    }

    /** Cerere de participare la o activitate văzută în comunitate (o aprobă organizatorul). */
    @PostMapping("/{id}/join")
    public Map<String, Object> join(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        return tasks.join(user, id);
    }

    @DeleteMapping("/{id}/join")
    public Map<String, Object> cancelJoin(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        return tasks.cancelJoin(user, id);
    }

    @PostMapping("/{id}/requests/{username}/approve")
    public Map<String, Object> approveRequest(@AuthenticationPrincipal AuthUser user, @PathVariable long id,
                                              @PathVariable String username) {
        return tasks.reviewRequest(user, id, username, true);
    }

    @PostMapping("/{id}/requests/{username}/decline")
    public Map<String, Object> declineRequest(@AuthenticationPrincipal AuthUser user, @PathVariable long id,
                                              @PathVariable String username) {
        return tasks.reviewRequest(user, id, username, false);
    }

    @GetMapping("/{id}/messages")
    public List<Map<String, Object>> messages(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        return tasks.messages(user, id);
    }

    @PostMapping("/{id}/messages")
    public Map<String, Object> sendMessage(@AuthenticationPrincipal AuthUser user, @PathVariable long id,
                                           @Valid @RequestBody MessageRequest request) {
        return tasks.sendMessage(user, id, request.text(), request.replyTo());
    }

    /** Reacția mea la un mesaj din chatul activității. */
    @PostMapping("/{id}/messages/{messageId}/reactions")
    public Map<String, Object> react(@AuthenticationPrincipal AuthUser user, @PathVariable long id, @PathVariable long messageId,
                                     @Valid @RequestBody ReactionRequest request) {
        return tasks.react(user, id, messageId, request.emoji());
    }

    @DeleteMapping("/{id}/messages/{messageId}")
    public Map<String, Object> deleteMessage(@AuthenticationPrincipal AuthUser user, @PathVariable long id, @PathVariable long messageId) {
        tasks.deleteMessage(user, id, messageId);
        return Map.of("ok", true);
    }

    /** Bifează sau debifează un sub-pas (orice membru). Întoarce activitatea. */
    @PostMapping("/{id}/steps/{stepId}")
    public Map<String, Object> toggleStep(@AuthenticationPrincipal AuthUser user, @PathVariable long id, @PathVariable long stepId) {
        return tasks.toggleStep(user, id, stepId);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        tasks.delete(user, id);
        return Map.of("ok", true);
    }

    public record TaskRequest(
            @NotBlank(message = "Titlul este obligatoriu.") @Size(max = 255, message = "Titlul e prea lung.") String title,
            String category,
            String priority,
            boolean isRecurring,
            boolean requiresLocation,
            @DecimalMin(value = "-90", message = "Latitudine invalidă.") @DecimalMax(value = "90", message = "Latitudine invalidă.") double latitude,
            @DecimalMin(value = "-180", message = "Longitudine invalidă.") @DecimalMax(value = "180", message = "Longitudine invalidă.") double longitude,
            @Min(value = 10, message = "Raza trebuie să fie între 10 și 10000 m.") @Max(value = 10000, message = "Raza trebuie să fie între 10 și 10000 m.") int radius,
            boolean requiresBiometrics,
            @NotNull(message = "Scadența este obligatorie.") LocalDate dueDate,
            /** Câmpul vechi (un singur prieten); clienții noi trimit „participants”. */
            @Size(max = 100) String friend,
            /** Usernamele prietenilor invitați; null = clientul nu știe de invitații multiple. */
            @Size(max = 29, message = "O activitate poate avea cel mult 30 de membri (cu tot cu tine).") List<@Size(max = 100) String> participants,
            /** Textul mai lung de pe ecranul de detalii; clienții vechi nu îl trimit (rămâne cel existent). */
            @Size(max = 2000, message = "Descrierea poate avea cel mult 2000 de caractere.") String description,
            /** La câte zile/săptămâni revine o activitate recurentă; lipsă = 1 (zilnic, ca la clienții vechi). */
            Integer repeatEvery,
            /** DAY sau WEEK; lipsă = DAY. */
            String repeatUnit,
            /** La WEEK: zilele în care revine (luni = 1, marți = 2, … duminică = 64); lipsă/0 = la N săptămâni după finalizare. */
            Integer repeatDays,
            /** Sub-pașii (checklist), în ordine; null = clientul nu știe de pași (rămân cei salvați). */
            List<String> steps) {
    }

    public record MessageRequest(
            @NotBlank(message = "Mesajul nu poate fi gol.")
            @Size(max = 2000, message = "Mesajul poate avea cel mult 2000 de caractere.") String text,
            /** Mesajul la care răspunzi (opțional). */ Long replyTo) {
    }

    public record ReactionRequest(@NotBlank(message = "Alege o reacție.") @Size(max = 16, message = "Reacție necunoscută.") String emoji) {
    }

    /** Câmpul vechi "mobileBiometricConfirmed" este ignorat: biometria se dovedește doar prin biometricToken. */
    public record CompletionRequest(
            @DecimalMin(value = "-90", message = "Latitudine invalidă.") @DecimalMax(value = "90", message = "Latitudine invalidă.") Double latitude,
            @DecimalMin(value = "-180", message = "Longitudine invalidă.") @DecimalMax(value = "180", message = "Longitudine invalidă.") Double longitude,
            Double accuracy,
            Boolean mocked,
            String biometricToken) {
    }
}
