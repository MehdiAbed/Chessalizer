package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.GameFacts;
import fr.mehdi.chessalizer.domain.model.GameOutcome;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.Termination;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameFactsExtractorTest {

    static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    static ImportedGame game(Color color, GameOutcome outcome, String date, String start, String end, String extra) {
        String pgn = "[White \"" + (color == Color.WHITE ? "me" : "opp") + "\"]\n[Black \"" + (color == Color.WHITE ? "opp" : "me") + "\"]\n"
                + "[UTCDate \"" + date + "\"]\n[UTCTime \"" + start + "\"]\n[EndDate \"" + date + "\"]\n[EndTime \"" + end + "\"]\n"
                + "[WhiteElo \"1500\"]\n[BlackElo \"1600\"]\n[TimeControl \"180+2\"]\n" + extra
                + "\n1. e4 {[%clk 0:03:00]} 1... e5 {[%clk 0:02:58]} 2. Nf3 {[%clk 0:02:30.5]} 2... Nc6 {[%clk 0:00:09.7]} 1-0\n";
        return new ImportedGame("", null, color, "opp", outcome, TimeClass.BLITZ, null, 2, pgn);
    }

    @Test
    void headersBecomeFacts() {
        var g = game(Color.WHITE, GameOutcome.WIN, "2024.01.15", "20:00:00", "20:10:00",
                "[Termination \"me won on time\"]\n");
        GameFacts f = GameFactsExtractor.extract(List.of(g), PARIS).getFirst();
        assertEquals(LocalDateTime.of(2024, 1, 15, 21, 0), f.start(), "UTC+1 en hiver");
        assertEquals(DayOfWeek.MONDAY, f.dayOfWeek());
        assertEquals(1500, f.playerElo());
        assertEquals(1600, f.opponentElo());
        assertEquals(180, f.baseSeconds());
        assertEquals(Termination.TIMEOUT, f.termination());
        assertEquals(4, f.plies());
        assertEquals(151 / 180.0, f.clockLeftRatio(), 1e-9, "dernière horloge des Blancs : 2:30.5 ≈ 151 s");
        assertEquals(1, f.sessionIndex());
        assertNull(f.previousInSession());
    }

    @Test
    void blackClockAndElo() {
        var g = game(Color.BLACK, GameOutcome.LOSS, "2024.07.15", "21:30:00", "21:40:00", "");
        GameFacts f = GameFactsExtractor.extract(List.of(g), PARIS).getFirst();
        assertEquals(LocalDateTime.of(2024, 7, 15, 23, 30), f.start(), "UTC+2 en été");
        assertEquals(1600, f.playerElo());
        assertEquals(10 / 180.0, f.clockLeftRatio(), 1e-9, "dernière horloge des Noirs : 9,7 s ≈ 10 s");
        assertEquals(Termination.OTHER, f.termination());
    }

    @Test
    void lateUtcGameMovesToTheNextLocalDay() {
        var g = game(Color.WHITE, GameOutcome.WIN, "2024.01.14", "23:30:00", "23:40:00", "");
        GameFacts f = GameFactsExtractor.extract(List.of(g), PARIS).getFirst();
        assertEquals(DayOfWeek.MONDAY, f.dayOfWeek(), "dimanche 23 h 30 UTC = lundi 0 h 30 à Paris");
        assertEquals(0, f.hour());
    }

    @Test
    void sessionsAndLossStreaks() {
        List<ImportedGame> games = List.of(
                game(Color.WHITE, GameOutcome.LOSS, "2024.01.15", "20:00:00", "20:10:00", ""),
                game(Color.WHITE, GameOutcome.LOSS, "2024.01.15", "20:15:00", "20:25:00", ""),
                game(Color.WHITE, GameOutcome.WIN, "2024.01.15", "20:55:00", "21:05:00", ""),   // 30 min pile : même session
                game(Color.WHITE, GameOutcome.LOSS, "2024.01.15", "21:36:00", "21:40:00", ""),  // 31 min : nouvelle session
                game(Color.WHITE, GameOutcome.LOSS, "2024.01.15", "21:45:00", "21:50:00", ""));
        // l'ordre d'entrée ne compte pas : tri chronologique
        List<GameFacts> facts = GameFactsExtractor.extract(games.reversed(), PARIS);
        assertEquals(List.of(1, 2, 3, 1, 2), facts.stream().map(GameFacts::sessionIndex).toList());
        assertEquals(List.of(0, 1, 2, 0, 1), facts.stream().map(GameFacts::lossStreakBefore).toList());
        assertNull(facts.get(0).previousInSession());
        assertEquals(GameOutcome.LOSS, facts.get(2).previousInSession());
        assertNull(facts.get(3).previousInSession());
    }

    @Test
    void gameWithoutUtcTimeIsSkipped() {
        var noTime = new ImportedGame("", null, Color.WHITE, "o", GameOutcome.WIN, TimeClass.BLITZ, null, 0,
                "[White \"me\"]\n\n1. e4 1-0\n");
        assertTrue(GameFactsExtractor.extract(List.of(noTime), PARIS).isEmpty());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "me won by resignation | RESIGNATION",
            "me won by checkmate | CHECKMATE",
            "opp won on time | TIMEOUT",
            "me won - game abandoned | ABANDONED",
            "Game drawn by agreement | AGREEMENT",
            "Game drawn by repetition | REPETITION",
            "Game drawn by stalemate | STALEMATE",
            "Game drawn by insufficient material | INSUFFICIENT_MATERIAL",
            "Game drawn by timeout vs insufficient material | TIMEOUT_VS_INSUFFICIENT_MATERIAL",
            "Game drawn by 50-move rule | FIFTY_MOVES",
            "something else | OTHER"
    })
    void terminations(String text, Termination expected) {
        assertEquals(expected, GameFactsExtractor.termination(text));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void missingTermination(String text) {
        assertEquals(text == null ? Termination.OTHER : Termination.OTHER, GameFactsExtractor.termination(text));
    }

    @Test
    void baseSeconds() {
        assertEquals(180, GameFactsExtractor.baseSeconds("180+2"));
        assertEquals(600, GameFactsExtractor.baseSeconds("600"));
        assertNull(GameFactsExtractor.baseSeconds("1/86400"));
        assertNull(GameFactsExtractor.baseSeconds(null));
        assertNull(GameFactsExtractor.baseSeconds("abc"));
    }

    @Test
    void lastClock() {
        String moves = "1. e4 {[%clk 1:00:00]} 1... e5 {[%clk 0:59:59.9]} 2. Nf3 {[%clk 0:00:05]}";
        assertEquals(5, GameFactsExtractor.lastClock(moves, Color.WHITE));
        assertEquals(3600, GameFactsExtractor.lastClock(moves, Color.BLACK));
        assertNull(GameFactsExtractor.lastClock("1. e4 e5", Color.WHITE));
        assertNull(GameFactsExtractor.lastClock(null, Color.WHITE));
    }

    @Test
    void nullsAreRejected() {
        assertThrows(NullPointerException.class, () -> GameFactsExtractor.extract(null, PARIS));
        assertThrows(NullPointerException.class, () -> GameFactsExtractor.extract(List.of(), null));
    }
}
