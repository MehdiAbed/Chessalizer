package fr.mehdi.chessalizer.domain.service;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.GameFacts;
import fr.mehdi.chessalizer.domain.model.GameOutcome;
import fr.mehdi.chessalizer.domain.model.Insight;
import fr.mehdi.chessalizer.domain.model.StatBucket;
import fr.mehdi.chessalizer.domain.model.Termination;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameStatisticsTest {

    /** 2024-01-01 est un lundi. */
    static GameFacts game(LocalDateTime start, GameOutcome outcome, Integer playerElo, Integer opponentElo) {
        return new GameFacts(start, Color.WHITE, outcome, TimeClass.BLITZ, 180, playerElo, opponentElo,
                Termination.RESIGNATION, 60, "Italian Game", 4, 0.5, 1, null, 0);
    }

    static GameFacts at(int hour) {
        return game(LocalDateTime.of(2024, 1, 1, hour, 0), GameOutcome.WIN, 1500, 1500);
    }

    static GameFacts with(int sessionIndex, GameOutcome previous, int streak, int plies, Integer gap) {
        return new GameFacts(LocalDateTime.of(2024, 1, 1, 12, 0), Color.BLACK, GameOutcome.DRAW, TimeClass.RAPID,
                600, 1500, gap == null ? null : 1500 + gap, Termination.AGREEMENT, plies, "F", 0, null,
                sessionIndex, previous, streak);
    }

    // ---------------------------------------------------------------- GameFacts

    @Test
    void expectedScoreFollowsTheEloFormula() {
        assertEquals(0.5, at(10).expectedScore(), 1e-9);
        var stronger = game(LocalDateTime.of(2024, 1, 1, 10, 0), GameOutcome.WIN, 1500, 1900);
        assertEquals(1 / 11.0, stronger.expectedScore(), 1e-9);              // +400 Elo : 1 chance sur 11
        assertEquals(1 - 1 / 11.0, stronger.residual(), 1e-9);
        assertEquals(400, stronger.eloGap());
        var noElo = game(LocalDateTime.of(2024, 1, 1, 10, 0), GameOutcome.LOSS, null, 1500);
        assertNull(noElo.expectedScore());
        assertNull(noElo.residual());
        assertNull(noElo.eloGap());
        assertEquals(0.0, noElo.actualScore());
        assertEquals(0.5, with(1, null, 0, 10, 0).actualScore());
    }

    @Test
    void factsValidation() {
        var t = LocalDateTime.of(2024, 1, 1, 0, 0);
        assertThrows(NullPointerException.class, () -> new GameFacts(null, Color.WHITE, GameOutcome.WIN, TimeClass.BLITZ, 1, 1, 1, Termination.OTHER, 1, "F", 0, null, 1, null, 0));
        assertThrows(IllegalArgumentException.class, () -> new GameFacts(t, Color.WHITE, GameOutcome.WIN, TimeClass.BLITZ, 1, 1, 1, Termination.OTHER, -1, "F", 0, null, 1, null, 0));
        assertThrows(IllegalArgumentException.class, () -> new GameFacts(t, Color.WHITE, GameOutcome.WIN, TimeClass.BLITZ, 1, 1, 1, Termination.OTHER, 1, "F", 0, null, 0, null, 0));
        assertThrows(IllegalArgumentException.class, () -> new GameFacts(t, Color.WHITE, GameOutcome.WIN, TimeClass.BLITZ, 1, 1, 1, Termination.OTHER, 1, "F", 0, null, 1, null, -1));
    }

    // ---------------------------------------------------------------- groupes

    @ParameterizedTest
    @CsvSource({"0, NIGHT", "5, NIGHT", "6, MORNING", "11, MORNING", "12, AFTERNOON", "17, AFTERNOON",
            "18, EVENING", "21, EVENING", "22, LATE", "23, LATE"})
    void dayParts(int hour, String expected) {
        assertEquals(expected, GameStatistics.dayPart(at(hour)));
    }

    @ParameterizedTest
    @CsvSource({"1, 1", "2, 2", "3, 3", "4, 4-5", "5, 4-5", "6, 6+", "40, 6+"})
    void sessionBuckets(int index, String expected) {
        assertEquals(expected, GameStatistics.sessionKey(with(index, GameOutcome.WIN, 0, 40, 0)));
    }

    @Test
    void streakBuckets() {
        assertEquals("FIRST", GameStatistics.streakKey(with(1, null, 0, 40, 0)));
        assertEquals("AFTER_WIN", GameStatistics.streakKey(with(2, GameOutcome.WIN, 0, 40, 0)));
        assertEquals("AFTER_DRAW", GameStatistics.streakKey(with(2, GameOutcome.DRAW, 0, 40, 0)));
        assertEquals("AFTER_1_LOSS", GameStatistics.streakKey(with(2, GameOutcome.LOSS, 1, 40, 0)));
        assertEquals("AFTER_2_LOSSES", GameStatistics.streakKey(with(3, GameOutcome.LOSS, 2, 40, 0)));
        assertEquals("AFTER_3_LOSSES", GameStatistics.streakKey(with(4, GameOutcome.LOSS, 3, 40, 0)));
        assertEquals("AFTER_3_LOSSES", GameStatistics.streakKey(with(9, GameOutcome.LOSS, 8, 40, 0)));
    }

    @ParameterizedTest
    @CsvSource({"-400, MUCH_WEAKER", "-151, MUCH_WEAKER", "-150, WEAKER", "-51, WEAKER", "-50, EQUAL", "0, EQUAL",
            "50, EQUAL", "51, STRONGER", "150, STRONGER", "151, MUCH_STRONGER"})
    void eloGapBuckets(int gap, String expected) {
        assertEquals(expected, GameStatistics.eloGapKey(with(1, null, 0, 40, gap)));
    }

    @Test
    void unknownEloGapIsSkipped() {
        assertNull(GameStatistics.eloGapKey(with(1, null, 0, 40, null)));
    }

    @ParameterizedTest
    @CsvSource({"0, SHORT", "39, SHORT", "40, MEDIUM", "100, MEDIUM", "101, LONG"})
    void lengthBuckets(int plies, String expected) {
        assertEquals(expected, GameStatistics.lengthKey(with(1, null, 0, plies, 0)));
    }

    // ---------------------------------------------------------------- calcul complet

    @Test
    void emptyInput() {
        var r = GameStatistics.compute(List.of());
        assertEquals(0, r.overall().games());
        assertNull(r.overall().residual());
        assertTrue(r.insights().isEmpty());
        assertEquals(24, r.dimensions().get("HOUR").size(), "les 24 heures sont toujours présentes");
        assertEquals(7, r.dimensions().get("WEEKDAY").size());
    }

    @Test
    void sundayOverperformanceIsDetected() {
        List<GameFacts> games = new ArrayList<>();
        // 60 dimanches (2024-01-07) : victoire 9 fois sur 10 alors que l'Elo prévoit 50 %
        for (int i = 0; i < 60; i++) {
            games.add(game(LocalDateTime.of(2024, 1, 7, 15, 0), i % 10 == 0 ? GameOutcome.LOSS : GameOutcome.WIN, 1500, 1500));
        }
        // 300 autres jours : moitié victoires, moitié défaites
        for (int i = 0; i < 300; i++) {
            games.add(game(LocalDateTime.of(2024, 1, 1 + i % 6, 15, 0), i % 2 == 0 ? GameOutcome.WIN : GameOutcome.LOSS, 1500, 1500));
        }
        var r = GameStatistics.compute(games);
        StatBucket sunday = r.dimensions().get("WEEKDAY").stream().filter(b -> b.key().equals("SUNDAY")).findFirst().orElseThrow();
        assertEquals(60, sunday.games());
        assertEquals(0.4, sunday.residual(), 1e-9);
        assertTrue(sunday.tStat() > 2.5);

        Insight top = r.insights().getFirst();
        assertTrue(top.positive());
        assertTrue(List.of("WEEKDAY", "WEEKEND").contains(top.dimension()));
        assertTrue(r.insights().stream().noneMatch(i -> i.dimension().equals("HOUR")), "les heures passent par DAYPART");
        assertTrue(r.insights().stream().noneMatch(i -> i.dimension().equals("ELO_GAP")));
        assertTrue(r.insights().size() <= GameStatistics.MAX_INSIGHTS);
    }

    @Test
    void smallGroupsAreNeverInsights() {
        List<GameFacts> games = new ArrayList<>();
        for (int i = 0; i < 29; i++) games.add(game(LocalDateTime.of(2024, 1, 7, 15, 0), GameOutcome.WIN, 1500, 1500));
        for (int i = 0; i < 29; i++) games.add(game(LocalDateTime.of(2024, 1, 2, 15, 0), GameOutcome.LOSS, 1500, 1500));
        var r = GameStatistics.compute(games);
        assertTrue(r.insights().stream().noneMatch(i -> i.dimension().equals("WEEKDAY")), "29 parties < 30");
    }

    @Test
    void gamesWithoutEloHaveNoResidual() {
        var r = GameStatistics.compute(List.of(game(LocalDateTime.of(2024, 1, 1, 9, 0), GameOutcome.WIN, null, null)));
        assertEquals(1, r.overall().games());
        assertNull(r.overall().residual());
        assertNull(r.overall().tStat());
    }

    @Test
    void terminationsAreCountedSeparately() {
        var t = LocalDateTime.of(2024, 1, 1, 9, 0);
        List<GameFacts> games = List.of(
                new GameFacts(t, Color.WHITE, GameOutcome.LOSS, TimeClass.BLITZ, 180, 1, 1, Termination.TIMEOUT, 50, "F", 0, null, 1, null, 0),
                new GameFacts(t, Color.WHITE, GameOutcome.LOSS, TimeClass.BLITZ, 180, 1, 1, Termination.TIMEOUT, 50, "F", 0, null, 1, null, 0),
                new GameFacts(t, Color.WHITE, GameOutcome.WIN, TimeClass.BLITZ, 180, 1, 1, Termination.CHECKMATE, 50, "F", 0, null, 1, null, 0),
                new GameFacts(t, Color.WHITE, GameOutcome.DRAW, TimeClass.BLITZ, 180, 1, 1, Termination.REPETITION, 50, "F", 0, null, 1, null, 0));
        var r = GameStatistics.compute(games);
        assertEquals(2, r.lossesBy().get(Termination.TIMEOUT));
        assertEquals(1, r.winsBy().get(Termination.CHECKMATE));
        assertFalse(r.lossesBy().containsKey(Termination.REPETITION), "les nulles ne sont ni des victoires ni des défaites");
    }

    @Test
    void tStatisticOfAConstantResidualIsZeroVarianceSafe() {
        // toutes les parties ont exactement le même écart : écart-type nul, pas de division par zéro
        List<GameFacts> games = new ArrayList<>();
        for (int i = 0; i < 40; i++) games.add(at(10));
        var r = GameStatistics.compute(games);
        assertEquals(0.5, r.overall().residual(), 1e-9);
        assertEquals(0.0, r.overall().tStat());
    }
}
