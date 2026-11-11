package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CriticalSequenceTest {

    static EvaluatedPly ply(int n, int before, int after) {
        return new EvaluatedPly(n, "m" + n, "e2e4", "fen" + n, before, after, false);
    }

    static CriticalSequence.Step step(int n, int before, int after) {
        return new CriticalSequence.Step(ply(n, before, after), null, null);
    }

    @ParameterizedTest
    @CsvSource({"1, WHITE, 1.", "2, BLACK, 1…", "19, WHITE, 10.", "20, BLACK, 10…"})
    void plyColorAndMoveNumber(int n, Color color, String number) {
        assertEquals(color, ply(n, 0, 0).color());
        assertEquals(number, ply(n, 0, 0).moveNumber());
    }

    @Test
    void plyClassificationAndWinDrop() {
        assertEquals(MoveClassification.BLUNDER, ply(1, 0, -300).classification());
        assertEquals(MoveClassification.BEST, ply(1, 0, 50).classification());
        assertEquals(MoveClassification.BOOK, new EvaluatedPly(1, "e4", "e2e4", "f", 0, -300, true).classification());
        assertEquals(WinProbability.drop(0, -300), ply(1, 0, -300).winDrop(), 1e-9);
    }

    @Test
    void plyValidation() {
        assertThrows(IllegalArgumentException.class, () -> ply(0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new EvaluatedPly(1, "e4", "e4", "f", 0, 0, false));
        assertThrows(NullPointerException.class, () -> new EvaluatedPly(1, null, "e2e4", "f", 0, 0, false));
        assertThrows(NullPointerException.class, () -> new EvaluatedPly(1, "e4", "e2e4", null, 0, 0, false));
    }

    @Test
    void sequenceAccessors() {
        var s = new CriticalSequence(Color.WHITE, List.of(step(5, 30, 20), step(6, -20, -10), step(7, 10, -250)));
        assertEquals("fen5", s.startFen());
        assertEquals(5, s.first().ply());
        assertEquals(7, s.error().ply());
        assertEquals(30, s.cpStart());
        assertEquals(-250, s.cpEnd());
        assertEquals(2, s.playerMoves());
        assertEquals(WinProbability.drop(30, -250), s.winDrop(), 1e-9);
    }

    @Test
    void stepBestMove() {
        var st = step(1, 0, 0);
        assertNull(st.bestSan());
        var withBest = st.withBest("d4", "d2d4");
        assertEquals("d4", withBest.bestSan());
        assertEquals("d2d4", withBest.bestUci());
        assertThrows(IllegalArgumentException.class, () -> st.withBest("d4", "d4"));
        assertThrows(NullPointerException.class, () -> new CriticalSequence.Step(null, null, null));
    }

    @Test
    void sequenceInvariants() {
        assertThrows(IllegalArgumentException.class, () -> new CriticalSequence(Color.WHITE, List.of()));
        // doit commencer et finir par un coup du joueur
        assertThrows(IllegalArgumentException.class, () -> new CriticalSequence(Color.WHITE, List.of(step(2, 0, 0))));
        assertThrows(IllegalArgumentException.class,
                () -> new CriticalSequence(Color.WHITE, List.of(step(1, 0, 0), step(2, 0, 0))));
        // demi-coups consécutifs
        assertThrows(IllegalArgumentException.class,
                () -> new CriticalSequence(Color.WHITE, List.of(step(1, 0, 0), step(3, 0, 0))));
        assertThrows(NullPointerException.class, () -> new CriticalSequence(null, List.of(step(1, 0, 0))));
        assertThrows(NullPointerException.class, () -> new CriticalSequence(Color.WHITE, null));
    }

    @Test
    void engineResult() {
        assertNull(new EngineResult(EngineScore.cp(0), null).bestMoveUci());
        assertEquals("e7e8q", new EngineResult(EngineScore.mate(1), "e7e8q").bestMoveUci());
        assertThrows(IllegalArgumentException.class, () -> new EngineResult(EngineScore.cp(0), "e4"));
        assertThrows(NullPointerException.class, () -> new EngineResult(null, null));
    }
}
