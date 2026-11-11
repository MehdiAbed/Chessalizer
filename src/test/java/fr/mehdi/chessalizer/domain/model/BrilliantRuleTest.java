package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BrilliantRuleTest {

    @ParameterizedTest(name = "sacrifice {0}, avant {1}, après {2} -> {3}")
    @CsvSource({
            // cas nominal
            "300, 0, 0, true",
            // sacrifice : borne 200
            "199, 0, 0, false",
            "200, 0, 0, true",
            "900, 0, 0, true",
            "0, 0, 0, false",
            // perte : borne 20
            "300, 50, 30, true",
            "300, 50, 29, false",
            "300, 50, 300, true",
            // avantage avant : borne 300
            "300, 300, 300, true",
            "300, 301, 301, false",
            "300, 438, 446, false",
            "300, 1000, 1000, false",
            // évaluation après : borne -100
            "300, -100, -100, true",
            "300, -90, -101, false",
            "300, -1000, -1000, false"
    })
    void rule(int sacrificed, int before, int after, boolean expected) {
        assertEquals(expected, BrilliantRule.isBrilliant(sacrificed, before, after));
    }

    @Test
    void candidateIsOnlyAboutMaterial() {
        assertFalse(BrilliantRule.isCandidate(199));
        assertTrue(BrilliantRule.isCandidate(200));
        assertTrue(BrilliantRule.isCandidate(Integer.MAX_VALUE));
        assertFalse(BrilliantRule.isCandidate(-1));
    }

    // ---------------------------------------------------------------- BrilliantMove

    static BrilliantMove move(Color color, int ply, int sacrificed) {
        return new BrilliantMove("Italian Game", color, ply, "Bxf7+", "c4f7", "e8f7", "fen", sacrificed, 0, 0,
                GameOutcome.WIN, TimeClass.BLITZ, "opp", LocalDate.of(2024, 1, 1), null, "pgn");
    }

    @Test
    void squaresForTheBoard() {
        BrilliantMove m = move(Color.WHITE, 7, 200);
        assertEquals("c4f7", m.uci());
        assertEquals("e8f7", m.captureUci());
        // pas de prise possible : autorisé (null)
        var noCapture = new BrilliantMove("F", Color.WHITE, 1, "e4", "e2e4", null, "f", 200, 0, 0,
                GameOutcome.WIN, TimeClass.BLITZ, "o", null, "", "p");
        assertEquals(null, noCapture.captureUci());
        assertThrows(IllegalArgumentException.class, () -> new BrilliantMove("F", Color.WHITE, 1, "e4", "e4", null,
                "f", 200, 0, 0, GameOutcome.WIN, TimeClass.BLITZ, "o", null, "", "p"));
        assertThrows(IllegalArgumentException.class, () -> new BrilliantMove("F", Color.WHITE, 1, "e4", "e2e4", "xx",
                "f", 200, 0, 0, GameOutcome.WIN, TimeClass.BLITZ, "o", null, "", "p"));
        assertThrows(NullPointerException.class, () -> new BrilliantMove("F", Color.WHITE, 1, "e4", null, null,
                "f", 200, 0, 0, GameOutcome.WIN, TimeClass.BLITZ, "o", null, "", "p"));
    }

    @ParameterizedTest
    @CsvSource({"WHITE, 7, 4.", "BLACK, 8, 4…", "WHITE, 1, 1."})
    void moveNumber(Color color, int ply, String expected) {
        assertEquals(expected, move(color, ply, 200).moveNumber());
    }

    @Test
    void brilliantMoveValidation() {
        assertEquals("", move(Color.WHITE, 7, 200).link());
        assertThrows(IllegalArgumentException.class, () -> move(Color.WHITE, 8, 200));
        assertThrows(IllegalArgumentException.class, () -> move(Color.BLACK, 7, 200));
        assertThrows(IllegalArgumentException.class, () -> move(Color.WHITE, 0, 200));
        assertThrows(IllegalArgumentException.class, () -> move(Color.WHITE, 7, -1));
        assertThrows(NullPointerException.class, () -> new BrilliantMove(null, Color.WHITE, 1, "e4", "e2e4", null,
                "f", 0, 0, 0, GameOutcome.WIN, TimeClass.BLITZ, "o", null, "", "p"));
        assertThrows(NullPointerException.class, () -> new BrilliantMove("F", Color.WHITE, 1, "e4", "e2e4", null,
                "f", 0, 0, 0, GameOutcome.WIN, TimeClass.BLITZ, "o", null, "", null));
    }
}
