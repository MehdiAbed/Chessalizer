package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class GamePhaseTest {
    @Test
    void firstPlyIsOpening(){
        assertEquals(GamePhase.OPENING, GamePhase.of(1));
    }

    @Test
    void ply20IsStillOpening() {
        assertEquals(GamePhase.OPENING, GamePhase.of(20));
    }

    @Test
    void plyZeroIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> GamePhase.of(0));
    }

    @Test
    void plySixtyOneIsEndGame() {
        assertEquals(GamePhase.ENDGAME, GamePhase.of(61));
    }
    @Test
    void plyTFiveIsMiddleGame(){
        assertEquals(GamePhase.MIDDLEGAME, GamePhase.of(25));
    }
}
