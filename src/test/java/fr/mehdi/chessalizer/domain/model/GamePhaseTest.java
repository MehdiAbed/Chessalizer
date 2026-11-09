package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class GamePhaseTest {

    /** Matériel réparti entre les deux camps, rangées du fond pleines (non dégarnies). */
    private static Material pieces(int total) {
        int white = Math.min(total, Material.MAX_PIECES_PER_SIDE);
        return new Material(white, total - white, 8, 8);
    }

    @Test
    void startPositionInBookIsOpening() {
        assertEquals(GamePhase.OPENING, GamePhase.of(true, Material.START));
    }

    @Test
    void startMaterialOutOfBookIsStillOpening() {
        assertEquals(GamePhase.OPENING, GamePhase.of(false, Material.START));
    }

    @Test
    void bookWinsOverMaterial() {
        assertEquals(GamePhase.OPENING, GamePhase.of(true, new Material(1, 1, 1, 1)));
    }

    @ParameterizedTest
    @CsvSource({
            "0, ENDGAME",
            "5, ENDGAME",
            "6, ENDGAME",
            "7, MIDDLEGAME",
            "10, MIDDLEGAME",
            "11, OPENING",
            "14, OPENING",
            "30, OPENING"
    })
    void phaseDependsOnPieceCountOutOfBook(int total, GamePhase expected) {
        assertEquals(expected, GamePhase.of(false, pieces(total)));
    }

    @ParameterizedTest
    @CsvSource({
            "8, 8, OPENING",
            "4, 4, OPENING",
            "3, 8, MIDDLEGAME",
            "8, 3, MIDDLEGAME",
            "0, 0, MIDDLEGAME"
    })
    void sparseBackRankStartsMiddlegame(int whiteBackRank, int blackBackRank, GamePhase expected) {
        assertEquals(expected, GamePhase.of(false, new Material(7, 7, whiteBackRank, blackBackRank)));
    }

    @Test
    void endgameWinsOverSparseBackRank() {
        assertEquals(GamePhase.ENDGAME, GamePhase.of(false, new Material(3, 3, 0, 0)));
    }

    @Test
    void nullMaterialIsRejected() {
        assertThrows(NullPointerException.class, () -> GamePhase.of(false, null));
        assertThrows(NullPointerException.class, () -> GamePhase.of(true, null));
    }

    @ParameterizedTest
    @CsvSource({
            "OPENING, OPENING, OPENING",
            "OPENING, MIDDLEGAME, MIDDLEGAME",
            "OPENING, ENDGAME, ENDGAME",
            "MIDDLEGAME, OPENING, MIDDLEGAME",
            "MIDDLEGAME, ENDGAME, ENDGAME",
            "ENDGAME, OPENING, ENDGAME",
            "ENDGAME, MIDDLEGAME, ENDGAME",
            "ENDGAME, ENDGAME, ENDGAME"
    })
    void atLeastNeverGoesBack(GamePhase current, GamePhase previous, GamePhase expected) {
        assertEquals(expected, current.atLeast(previous));
    }

    @ParameterizedTest
    @EnumSource(GamePhase.class)
    void atLeastNullIsRejected(GamePhase phase) {
        assertThrows(NullPointerException.class, () -> phase.atLeast(null));
    }

    @Test
    void thresholdsAreCoherent() {
        assertEquals(6, GamePhase.ENDGAME_MAX_PIECES);
        assertEquals(10, GamePhase.MIDDLEGAME_MAX_PIECES);
    }
}
