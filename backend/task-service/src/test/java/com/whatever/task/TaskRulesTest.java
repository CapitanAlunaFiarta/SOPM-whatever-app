package com.whatever.task;

import com.whatever.task.security.JwtService;
import com.whatever.task.tasks.TaskRules;
import com.whatever.task.web.ApiException;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskRulesTest {
    private static final String SECRET = "test-secret-test-secret-test-secret-0123456789";
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 27);

    @Test
    void streakCountsConsecutiveDays() {
        assertEquals(1, TaskRules.nextStreak(0, null, TODAY));
        assertEquals(5, TaskRules.nextStreak(5, TODAY, TODAY));
        assertEquals(6, TaskRules.nextStreak(5, TODAY.minusDays(1), TODAY));
        assertEquals(1, TaskRules.nextStreak(5, TODAY.minusDays(2), TODAY));
    }

    @Test
    void freezesResetEveryMonth() {
        assertEquals(1, TaskRules.availableFreezes(1, TODAY.withDayOfMonth(1), TODAY));
        assertEquals(3, TaskRules.availableFreezes(0, TODAY.minusMonths(1).withDayOfMonth(1), TODAY));
        assertEquals(3, TaskRules.availableFreezes(0, null, TODAY));
    }

    @Test
    void freezeCoversOneMissedDay() {
        assertEquals(TODAY.minusDays(1), TaskRules.lastActiveAfterFreeze(TODAY.minusDays(2), TODAY));
        assertEquals(TODAY, TaskRules.lastActiveAfterFreeze(TODAY, TODAY));
        assertNull(TaskRules.lastActiveAfterFreeze(null, TODAY));
    }

    @Test
    void legacyValuesAreNormalized() {
        assertEquals("CHORES", TaskRules.category("General"));
        assertEquals("CHORES", TaskRules.category(""));
        assertEquals("SPORT", TaskRules.category("sănătate"));
        assertEquals("STUDY", TaskRules.category("Proiect Echipă"));
        assertEquals("ENTERTAINMENT", TaskRules.category("entertainment"));
        assertEquals("CHORES", TaskRules.storedCategory("ceva vechi"));
        assertEquals("Medium", TaskRules.priority("Normal"));
        assertThrows(ApiException.class, () -> TaskRules.category("Altceva"));
        assertThrows(ApiException.class, () -> TaskRules.priority("Urgent"));
    }

    @Test
    void distanceIsRoughlyCorrect() {
        double meters = TaskRules.distanceMeters(45.6525, 25.5888, 45.6534, 25.5888);
        assertTrue(meters > 95 && meters < 105, "~100m, a fost " + meters);
    }

    @Test
    void biometricTokenIsBoundToUserAndTask() {
        JwtService jwt = new JwtService(SECRET);
        var key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        String token = Jwts.builder().subject("ana@example.com").claim("typ", "biometric").claim("taskId", 12L)
                .expiration(new Date(System.currentTimeMillis() + 60_000)).signWith(key, Jwts.SIG.HS256).compact();
        assertTrue(jwt.isValidBiometric(token, "ana@example.com", 12));
        assertTrue(jwt.isValidBiometric("Bearer " + token, "ana@example.com", 12));
        assertFalse(jwt.isValidBiometric(token, "ana@example.com", 13));
        assertFalse(jwt.isValidBiometric(token, "bob@example.com", 12));
        assertTrue(jwt.parseAccess(token).isEmpty());
        assertFalse(jwt.isValidBiometric(null, "ana@example.com", 12));
    }

    @Test
    void invitedUsernamesAreCleanedAndUnique() {
        assertEquals(List.of("ana", "ion"), TaskRules.invitedUsernames(Arrays.asList("@ana", " ion ", "", null, "ana"), null));
        // Clienții vechi trimit doar „friend”.
        assertEquals(List.of("ana"), TaskRules.invitedUsernames(null, "@ana"));
        assertEquals(List.of(), TaskRules.invitedUsernames(null, " "));
        // Lista nouă (chiar goală) are prioritate față de câmpul vechi.
        assertEquals(List.of(), TaskRules.invitedUsernames(List.of(), "ana"));
        // 29 de invitați + organizatorul = 30 de membri, limita unei activități.
        List<String> enough = Collections.nCopies(29, "x").stream().map(value -> value + Math.random()).toList();
        assertEquals(29, TaskRules.invitedUsernames(enough, null).size());
        List<String> tooMany = Collections.nCopies(30, "x").stream().map(value -> value + Math.random()).toList();
        assertEquals(400, assertThrows(ApiException.class, () -> TaskRules.invitedUsernames(tooMany, null)).status());
    }

    @Test
    void anActivityHasAtMostThirtyMembers() {
        assertEquals(30, TaskRules.MAX_MEMBERS);
        assertFalse(TaskRules.isFull(28));
        assertTrue(TaskRules.isFull(29));
    }

    @Test
    void confirmationDependsOnRecurrence() {
        assertFalse(TaskRules.confirmed(null, false, TODAY));
        assertTrue(TaskRules.confirmed(TODAY.minusDays(3), false, TODAY));
        assertFalse(TaskRules.confirmed(TODAY.minusDays(1), true, TODAY));
        assertTrue(TaskRules.confirmed(TODAY, true, TODAY));
    }

    @Test
    void groupChatClosesFiveDaysAfterTheActivityEnds() {
        Instant finished = Instant.parse("2026-11-20T10:00:00Z");
        assertEquals(Instant.parse("2026-11-25T10:00:00Z"), TaskRules.chatClosesAt(finished));
        assertNull(TaskRules.chatClosesAt(null));
    }

    @Test
    void recurringActivitiesComeBackAfterTheChosenInterval() {
        // Clienții vechi nu trimit intervalul: zilnic, ca înainte.
        assertEquals("DAY", TaskRules.repeatUnit(null));
        assertEquals("WEEK", TaskRules.repeatUnit("week"));
        assertEquals(1, TaskRules.repeatEvery(null, "DAY"));
        assertEquals(TODAY.plusDays(1), TaskRules.nextDue(TODAY, 1, "DAY"));
        assertEquals(TODAY.plusDays(3), TaskRules.nextDue(TODAY, 3, "DAY"));
        assertEquals(TODAY.plusWeeks(2), TaskRules.nextDue(TODAY, 2, "WEEK"));
        assertEquals(365, TaskRules.repeatEvery(365, "DAY"));
        assertEquals(52, TaskRules.repeatEvery(52, "WEEK"));
        assertThrows(ApiException.class, () -> TaskRules.repeatUnit("MONTH"));
        assertThrows(ApiException.class, () -> TaskRules.repeatEvery(0, "DAY"));
        assertThrows(ApiException.class, () -> TaskRules.repeatEvery(53, "WEEK"));
        assertThrows(ApiException.class, () -> TaskRules.repeatEvery(366, "DAY"));
        assertEquals("", TaskRules.description(null));
        assertEquals("Adu mingea", TaskRules.description("  Adu mingea \n"));
    }

    @Test
    void weekdayRepeatsComeBackOnTheChosenDays() {
        int mondayWednesdayFriday = 1 | 4 | 16;
        LocalDate friday = TODAY;
        assertEquals(LocalDate.of(2026, 11, 30), TaskRules.nextDue(friday, 1, "WEEK", mondayWednesdayFriday));
        assertEquals(friday, TaskRules.nextDue(LocalDate.of(2026, 11, 25), 1, "WEEK", mondayWednesdayFriday));
        // La fiecare 2 săptămâni: după vinerea ultimei zile alese sare o săptămână.
        assertEquals(LocalDate.of(2026, 12, 7), TaskRules.nextDue(friday, 2, "WEEK", mondayWednesdayFriday));
        assertEquals(LocalDate.of(2026, 11, 30), TaskRules.onDays(LocalDate.of(2026, 11, 28), mondayWednesdayFriday));
        assertEquals(friday, TaskRules.onDays(friday, 0));
        assertEquals(friday.plusWeeks(1), TaskRules.nextDue(friday, 1, "WEEK", 0));
        assertEquals(mondayWednesdayFriday, TaskRules.repeatDays(mondayWednesdayFriday, "WEEK"));
        assertEquals(0, TaskRules.repeatDays(mondayWednesdayFriday, "DAY"));
        assertThrows(ApiException.class, () -> TaskRules.repeatDays(128, "WEEK"));
    }

    @Test
    void stepsAreTrimmedAndLimited() {
        assertNull(TaskRules.steps(null));
        assertEquals(List.of("Încălzire", "3 ture"), TaskRules.steps(Arrays.asList("  Încălzire ", "", null, "3 ture")));
        assertThrows(ApiException.class, () -> TaskRules.steps(Collections.nCopies(21, "pas")));
        assertThrows(ApiException.class, () -> TaskRules.steps(List.of("x".repeat(201))));
    }
}
