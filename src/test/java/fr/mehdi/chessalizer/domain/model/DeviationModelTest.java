package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DeviationModelTest {

    static final String FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    static Deviation deviation(Color color, int ply) {
        return new Deviation("Family", null, color, ply, "", FEN, "e4", "e2e4", FEN, List.of("d4"), List.of("d2d4"),
                GameOutcome.WIN, TimeClass.BLITZ, null, null);
    }

    static DeviationGroup group(Color color, int ply) {
        return new DeviationGroup(null, color, ply, "", FEN, "e4", "e2e4", FEN, List.of(), List.of(),
                ScoreCard.EMPTY.add(GameOutcome.WIN), List.of(), null);
    }

    // ---------------------------------------------------------------- notation UCI

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"e2e4", "e1g1", "e7e8q", "a7a8N", "h1a8"})
    void validUci(String uci) {
        assertEquals(uci, Uci.check(uci));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "e4", "e2e9", "i2i4", "e2e4k", "e2-e4", "E2E4", "e2e4qq", "0-0"})
    void invalidUci(String uci) {
        assertThrows(IllegalArgumentException.class, () -> Uci.check(uci));
    }

    @Test
    void uciListMustMatchSanList() {
        assertThrows(IllegalArgumentException.class, () -> Uci.checkAll(List.of("e2e4"), 2));
        assertThrows(IllegalArgumentException.class, () -> Uci.checkAll(List.of("bad"), 1));
        assertThrows(NullPointerException.class, () -> Uci.checkAll(null, 0));
        assertThrows(NullPointerException.class, () -> Uci.check(null));
        assertEquals(List.of(), Uci.checkAll(List.of(), 0));
        // la taille de theoryUci doit correspondre à theoryMoves
        assertThrows(IllegalArgumentException.class, () -> new Deviation("F", null, Color.WHITE, 1, "", FEN, "e4", "e2e4",
                FEN, List.of("d4", "c4"), List.of("d2d4"), GameOutcome.WIN, TimeClass.BLITZ, "", null));
        assertThrows(IllegalArgumentException.class, () -> new DeviationGroup(null, Color.WHITE, 1, "", FEN, "e4", "e4",
                FEN, List.of(), List.of(), ScoreCard.EMPTY, List.of(), null));
    }

    // ---------------------------------------------------------------- Deviation

    @ParameterizedTest
    @CsvSource({"WHITE, 1, 1.", "BLACK, 2, 1…", "WHITE, 5, 3.", "BLACK, 6, 3…", "BLACK, 40, 20…"})
    void moveNumber(Color color, int ply, String expected) {
        assertEquals(expected, deviation(color, ply).moveNumber());
        assertEquals(expected, group(color, ply).moveNumber());
    }

    @Test
    void plyMustMatchColor() {
        assertThrows(IllegalArgumentException.class, () -> deviation(Color.WHITE, 2));
        assertThrows(IllegalArgumentException.class, () -> deviation(Color.BLACK, 1));
        assertThrows(IllegalArgumentException.class, () -> deviation(Color.WHITE, 0));
        assertThrows(IllegalArgumentException.class, () -> deviation(Color.BLACK, -2));
    }

    @Test
    void nullLinkBecomesEmptyAndTheoryIsCopied() {
        List<String> theory = new ArrayList<>(List.of("d4"));
        List<String> theoryUci = new ArrayList<>(List.of("d2d4"));
        Deviation d = new Deviation("F", null, Color.WHITE, 1, "", FEN, "e4", "e2e4", FEN, theory, theoryUci,
                GameOutcome.LOSS, TimeClass.RAPID, null, null);
        theory.clear();
        theoryUci.clear();
        assertEquals("", d.link());
        assertEquals(List.of("d4"), d.theoryMoves());
        assertEquals(List.of("d2d4"), d.theoryUci());
    }

    @Test
    void deviationNullsAreRejected() {
        var t = List.<String>of();
        var o = GameOutcome.WIN;
        var tc = TimeClass.BLITZ;
        assertThrows(NullPointerException.class, () -> new Deviation(null, null, Color.WHITE, 1, "", FEN, "e4", "e2e4", FEN, t, t, o, tc, "", null));
        assertThrows(NullPointerException.class, () -> new Deviation("F", null, null, 1, "", FEN, "e4", "e2e4", FEN, t, t, o, tc, "", null));
        assertThrows(NullPointerException.class, () -> new Deviation("F", null, Color.WHITE, 1, null, FEN, "e4", "e2e4", FEN, t, t, o, tc, "", null));
        assertThrows(NullPointerException.class, () -> new Deviation("F", null, Color.WHITE, 1, "", null, "e4", "e2e4", FEN, t, t, o, tc, "", null));
        assertThrows(NullPointerException.class, () -> new Deviation("F", null, Color.WHITE, 1, "", FEN, null, "e2e4", FEN, t, t, o, tc, "", null));
        assertThrows(NullPointerException.class, () -> new Deviation("F", null, Color.WHITE, 1, "", FEN, "e4", null, FEN, t, t, o, tc, "", null));
        assertThrows(NullPointerException.class, () -> new Deviation("F", null, Color.WHITE, 1, "", FEN, "e4", "e2e4", null, t, t, o, tc, "", null));
        assertThrows(NullPointerException.class, () -> new Deviation("F", null, Color.WHITE, 1, "", FEN, "e4", "e2e4", FEN, null, t, o, tc, "", null));
        assertThrows(NullPointerException.class, () -> new Deviation("F", null, Color.WHITE, 1, "", FEN, "e4", "e2e4", FEN, t, null, o, tc, "", null));
        assertThrows(NullPointerException.class, () -> new Deviation("F", null, Color.WHITE, 1, "", FEN, "e4", "e2e4", FEN, t, t, null, tc, "", null));
        assertThrows(NullPointerException.class, () -> new Deviation("F", null, Color.WHITE, 1, "", FEN, "e4", "e2e4", FEN, t, t, o, null, "", null));
    }

    // ---------------------------------------------------------------- DeviationGroup

    @ParameterizedTest
    @CsvSource({
            "30, 30, 0, BEST",
            "30, 20, 10, BEST",
            "30, -20, 50, GOOD",
            "30, -71, 101, MISTAKE",
            "0, -251, 251, BLUNDER",
            "-200, 100, 0, BEST",
            "1000, -1000, 2000, BLUNDER"
    })
    void evaluationLossAndClassification(int before, int after, int loss, MoveClassification expected) {
        var e = new DeviationGroup.Evaluation(before, after);
        assertEquals(loss, e.cpLoss());
        assertEquals(expected, e.classification());
    }

    @Test
    void withEvaluationKeepsEverythingElse() {
        DeviationGroup g = group(Color.WHITE, 3);
        assertNull(g.evaluation());
        DeviationGroup evaluated = g.withEvaluation(new DeviationGroup.Evaluation(10, -90));
        assertEquals(100, evaluated.evaluation().cpLoss());
        assertEquals(g.withEvaluation(null), g);
        assertEquals(1, evaluated.count());
        assertEquals(g.san(), evaluated.san());
    }

    @Test
    void groupNullsAreRejected() {
        var s = ScoreCard.EMPTY;
        var t = List.<String>of();
        var u = "e2e4";
        assertThrows(NullPointerException.class, () -> new DeviationGroup(null, null, 1, "", FEN, "e4", u, FEN, t, t, s, t, null));
        assertThrows(NullPointerException.class, () -> new DeviationGroup(null, Color.WHITE, 1, null, FEN, "e4", u, FEN, t, t, s, t, null));
        assertThrows(NullPointerException.class, () -> new DeviationGroup(null, Color.WHITE, 1, "", null, "e4", u, FEN, t, t, s, t, null));
        assertThrows(NullPointerException.class, () -> new DeviationGroup(null, Color.WHITE, 1, "", FEN, null, u, FEN, t, t, s, t, null));
        assertThrows(NullPointerException.class, () -> new DeviationGroup(null, Color.WHITE, 1, "", FEN, "e4", null, FEN, t, t, s, t, null));
        assertThrows(NullPointerException.class, () -> new DeviationGroup(null, Color.WHITE, 1, "", FEN, "e4", u, null, t, t, s, t, null));
        assertThrows(NullPointerException.class, () -> new DeviationGroup(null, Color.WHITE, 1, "", FEN, "e4", u, FEN, null, t, s, t, null));
        assertThrows(NullPointerException.class, () -> new DeviationGroup(null, Color.WHITE, 1, "", FEN, "e4", u, FEN, t, null, s, t, null));
        assertThrows(NullPointerException.class, () -> new DeviationGroup(null, Color.WHITE, 1, "", FEN, "e4", u, FEN, t, t, null, t, null));
        assertThrows(NullPointerException.class, () -> new DeviationGroup(null, Color.WHITE, 1, "", FEN, "e4", u, FEN, t, t, s, null, null));
    }

    // ---------------------------------------------------------------- DeviationSummary

    @ParameterizedTest
    @CsvSource({"10, 0, 0.0", "10, 5, 0.5", "10, 10, 1.0", "0, 0, 0.0", "3, 1, 0.3333333333"})
    void deviationRate(int games, int deviations, double expected) {
        var s = new DeviationSummary("F", Color.WHITE, games, deviations, Math.min(deviations, 1), ScoreCard.EMPTY, 0);
        assertEquals(expected, s.deviationRate(), 1e-9);
    }

    @Test
    void summaryInvariants() {
        assertDoesNotThrow(() -> new DeviationSummary("F", Color.WHITE, 5, 5, 5, ScoreCard.EMPTY, 3.5));
        assertThrows(IllegalArgumentException.class, () -> new DeviationSummary("F", Color.WHITE, 4, 5, 1, ScoreCard.EMPTY, 0));
        assertThrows(IllegalArgumentException.class, () -> new DeviationSummary("F", Color.WHITE, 5, 2, 3, ScoreCard.EMPTY, 0));
        assertThrows(IllegalArgumentException.class, () -> new DeviationSummary("F", Color.WHITE, -1, 0, 0, ScoreCard.EMPTY, 0));
        assertThrows(NullPointerException.class, () -> new DeviationSummary(null, Color.WHITE, 1, 0, 0, ScoreCard.EMPTY, 0));
        assertThrows(NullPointerException.class, () -> new DeviationSummary("F", null, 1, 0, 0, ScoreCard.EMPTY, 0));
        assertThrows(NullPointerException.class, () -> new DeviationSummary("F", Color.WHITE, 1, 0, 0, null, 0));
    }
}
