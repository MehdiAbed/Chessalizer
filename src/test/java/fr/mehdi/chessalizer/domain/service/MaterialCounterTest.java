package fr.mehdi.chessalizer.domain.service;

import com.github.bhlangonijr.chesslib.Board;
import fr.mehdi.chessalizer.domain.model.Material;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MaterialCounterTest {

    private static Material of(String fen) {
        Board board = new Board();
        board.loadFromFen(fen);
        return MaterialCounter.of(board);
    }

    @Test
    void startPosition() {
        assertEquals(Material.START, MaterialCounter.of(new Board()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            // rois seuls
            "4k3/8/8/8/8/8/8/4K3 w - - 0 1 | 0 | 0 | 1 | 1",
            // rois + pions : les pions ne comptent pas comme pièces, ni le roi
            "4k3/pppppppp/8/8/8/8/PPPPPPPP/4K3 w - - 0 1 | 0 | 0 | 1 | 1",
            // finale de tours : une tour chacun
            "r3k3/8/8/8/8/8/8/R3K3 w - - 0 1 | 1 | 1 | 2 | 2",
            // pièces développées hors de la rangée du fond
            "4k3/8/2nbbn2/8/8/2NBBN2/8/4K3 w - - 0 1 | 4 | 4 | 1 | 1",
            // tours et roi blancs sur la 1re rangée, roi noir seul sur la 8e
            "4k3/8/8/8/8/8/8/R3K2R w KQ - 0 1 | 2 | 0 | 3 | 1",
            // 9 dames (8 promotions) côté blanc
            "4k3/8/8/8/QQQQQQQQ/8/8/Q3K3 w - - 0 1 | 9 | 0 | 2 | 1"
    })
    void countsPiecesAndBackRanks(String fen, int whitePieces, int blackPieces, int whiteBackRank, int blackBackRank) {
        assertEquals(new Material(whitePieces, blackPieces, whiteBackRank, blackBackRank), of(fen));
    }

    @Test
    void nullBoardIsRejected() {
        assertThrows(NullPointerException.class, () -> MaterialCounter.of(null));
    }
}
