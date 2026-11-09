package fr.mehdi.chessalizer.infrastructure.openings;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import fr.mehdi.chessalizer.domain.model.Opening;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LichessOpeningBookTest {

    private static LichessOpeningBook book;

    @BeforeAll
    static void load() {
        book = new LichessOpeningBook();
    }

    private static String fenAfter(String sanMoves) {
        MoveList moves = new MoveList();
        moves.loadFromSan(sanMoves);
        Board board = new Board();
        for (Move m : moves) board.doMove(m);
        return board.getFen();
    }

    @Test
    void wholeDatabaseIsLoaded() {
        assertTrue(book.size() > 3000, "positions = " + book.size());
    }

    @Test
    void firstMoveIsBookAndNamed() {
        String fen = fenAfter("e4");
        assertTrue(book.contains(fen));
        assertEquals("B00", book.name(fen).map(Opening::eco).orElseThrow());
    }

    @Test
    void knownOpeningIsNamed() {
        Opening o = book.name(fenAfter("e4 e6")).orElseThrow();
        assertEquals(new Opening("C00", "French Defense"), o);
    }

    @Test
    void sicilianNajdorf() {
        Opening o = book.name(fenAfter("e4 c5 Nf3 d6 d4 cxd4 Nxd4 Nf6 Nc3 a6")).orElseThrow();
        assertEquals("B90", o.eco());
        assertTrue(o.name().contains("Najdorf"), o.name());
    }

    @Test
    void transpositionIsRecognised() {
        // même position par deux ordres de coups ; la 1re finit par une poussée de 2 cases (case en passant)
        assertTrue(book.contains(fenAfter("Nf3 d5 d4")));
        assertEquals(book.name(fenAfter("d4 d5 Nf3")), book.name(fenAfter("Nf3 d5 d4")));
    }

    @Test
    void moveCountersAreIgnored() {
        String fen = fenAfter("e4 e5");
        String otherCounters = fen.replaceAll("\\d+ \\d+$", "37 99");
        assertTrue(book.contains(otherCounters));
    }

    @Test
    void absurdPositionIsNotBook() {
        String fen = fenAfter("a4 h5 Ra3 Rh6 Rb3 Rg6");
        assertFalse(book.contains(fen));
        assertTrue(book.name(fen).isEmpty());
    }

    @Test
    void startPositionIsNotANamedLine() {
        assertTrue(book.name(new Board().getFen()).isEmpty());
    }

    @Test
    void keyKeepsPiecesSideAndCastlingOnly() {
        assertEquals("8/8/8/8/8/8/8/K6k w -",
                LichessOpeningBook.key("8/8/8/8/8/8/8/K6k w - e3 12 40"));
        assertEquals("8/8/8/8/8/8/8/K6k b KQ", LichessOpeningBook.key("  8/8/8/8/8/8/8/K6k   b KQ  -  "));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "8/8/8", "8/8/8/8/8/8/8/K6k w"})
    void invalidFenIsRejected(String fen) {
        Class<? extends Throwable> expected = fen == null ? NullPointerException.class : IllegalArgumentException.class;
        assertThrows(expected, () -> book.contains(fen));
    }

    @Test
    void missingFileFailsFast() {
        assertThrows(IllegalStateException.class, () -> new LichessOpeningBook(List.of("openings/nope.tsv")));
    }

    @Test
    void emptyFileListGivesEmptyBook() {
        var empty = new LichessOpeningBook(List.of());
        assertEquals(0, empty.size());
        assertFalse(empty.contains(fenAfter("e4")));
    }
}
