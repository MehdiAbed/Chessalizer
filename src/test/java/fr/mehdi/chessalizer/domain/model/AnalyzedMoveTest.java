package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AnalyzedMoveTest {

    private static MoveEvaluation eval(int ply, int before, int after) {
        return new MoveEvaluation(ply, "e4", before, after);
    }

    @ParameterizedTest
    @CsvSource({"1, WHITE", "2, BLACK", "3, WHITE", "60, BLACK", "2147483647, WHITE"})
    void colorIsDerivedFromPly(int ply, Color color) {
        assertEquals(color, AnalyzedMove.of(eval(ply, 0, 0), GamePhase.OPENING, false).color());
    }

    @Test
    void phaseAndBookAreKept() {
        MoveEvaluation evaluation = eval(1, 20, 10);
        AnalyzedMove move = AnalyzedMove.of(evaluation, GamePhase.ENDGAME, true);
        assertSame(evaluation, move.evaluation());
        assertEquals(GamePhase.ENDGAME, move.phase());
        assertEquals(true, move.book());
    }

    @Test
    void bookMoveIsClassifiedBookWhateverTheLoss() {
        assertEquals(MoveClassification.BOOK, AnalyzedMove.of(eval(1, 0, -900), GamePhase.OPENING, true).classification());
        assertEquals(MoveClassification.BOOK, AnalyzedMove.of(eval(1, 0, 0), GamePhase.OPENING, true).classification());
    }

    @ParameterizedTest
    @CsvSource({"0, 0, BEST", "0, -50, GOOD", "0, -100, INACCURACY", "0, -250, MISTAKE", "0, -251, BLUNDER"})
    void nonBookMoveUsesLoss(int before, int after, MoveClassification expected) {
        assertEquals(expected, AnalyzedMove.of(eval(1, before, after), GamePhase.MIDDLEGAME, false).classification());
    }

    @Test
    void brilliantComesAfterBookButBeforeLoss() {
        MoveEvaluation e = eval(1, 0, 0);
        assertEquals(MoveClassification.BRILLIANT, AnalyzedMove.of(e, GamePhase.MIDDLEGAME, false, true).classification());
        assertEquals(MoveClassification.BOOK, AnalyzedMove.of(e, GamePhase.OPENING, true, true).classification());
        assertEquals(MoveClassification.BEST, AnalyzedMove.of(e, GamePhase.MIDDLEGAME, false, false).classification());
        assertEquals(false, AnalyzedMove.of(e, GamePhase.OPENING, false).brilliant(), "3 arguments = pas brillant");
    }

    @Test
    void nullArgumentsAreRejected() {
        MoveEvaluation e = eval(1, 0, 0);
        assertThrows(NullPointerException.class, () -> AnalyzedMove.of(null, GamePhase.OPENING, false, false));
        assertThrows(NullPointerException.class, () -> AnalyzedMove.of(e, null, false));
        assertThrows(NullPointerException.class, () -> new AnalyzedMove(null, Color.WHITE, GamePhase.OPENING, false, false));
        assertThrows(NullPointerException.class, () -> new AnalyzedMove(e, null, GamePhase.OPENING, false, false));
        assertThrows(NullPointerException.class, () -> new AnalyzedMove(e, Color.WHITE, null, false, false));
    }

    @Test
    void gameAnalysisCountsLeadingBookMovesOnly() {
        List<AnalyzedMove> moves = List.of(
                AnalyzedMove.of(eval(1, 0, 0), GamePhase.OPENING, true),
                AnalyzedMove.of(eval(2, 0, 0), GamePhase.OPENING, true),
                AnalyzedMove.of(eval(3, 0, 0), GamePhase.OPENING, false),
                AnalyzedMove.of(eval(4, 0, 0), GamePhase.OPENING, true));
        assertEquals(2, new GameAnalysis(null, moves).bookMoves());
        assertEquals(0, new GameAnalysis(null, List.of()).bookMoves());
    }

    @Test
    void gameAnalysisCopiesMoves() {
        List<AnalyzedMove> source = new ArrayList<>();
        source.add(AnalyzedMove.of(eval(1, 0, 0), GamePhase.OPENING, true));
        GameAnalysis analysis = new GameAnalysis(null, source);
        source.clear();
        assertEquals(1, analysis.moves().size());
        assertThrows(UnsupportedOperationException.class, () -> analysis.moves().clear());
        assertThrows(NullPointerException.class, () -> new GameAnalysis(null, null));
    }
}
