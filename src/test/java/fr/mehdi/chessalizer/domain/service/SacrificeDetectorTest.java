package fr.mehdi.chessalizer.domain.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.PieceType;
import com.github.bhlangonijr.chesslib.move.Move;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SacrificeDetectorTest {

    /** Matériel sacrifié par le coup {@code uci} dans la position {@code fen}. */
    static int sacrificed(String fen, String uci) {
        Board board = new Board();
        board.loadFromFen(fen);
        String before = board.getFen();
        Move move = board.legalMoves().stream().filter(m -> m.toString().equals(uci)).findFirst()
                .orElseThrow(() -> new AssertionError("coup illégal " + uci));
        int result = SacrificeDetector.sacrificedMaterial(board, move);
        assertEquals(before, board.getFen(), "la position ne doit pas être modifiée");
        return result;
    }

    @ParameterizedTest(name = "{2}")
    @CsvSource(delimiter = '|', value = {
            // Fxf7+ : le fou (300) prend un pion (100), le roi reprend -> 200
            "r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 0 4 | c4f7 | 200",
            // Dg5?? prise par le cavalier -> 900
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 1 2 | d8g5 | 900",
            // prise gratuite d'un pion -> 0
            "rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2 | e4d5 | 0",
            // coup tranquille sur une case non attaquée -> 0
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2 | d1h5 | 0",
            // pion poussé sur une case attaquée mais défendu : échange égal -> 0
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1 | d7d5 | 0",
            // Dxf7# : le roi ne peut pas reprendre (case défendue par le fou) -> 0
            "r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4 | h5f7 | 0",
            // tour contre cavalier défendu par le pion b7 : Txc6 bxc6 -> 500 - 300 = 200
            "4k3/1p6/2n5/8/8/8/8/2R1K3 w - - 0 1 | c1c6 | 200",
            // tour prend un cavalier non défendu -> 0
            "4k3/8/2n5/8/8/8/8/2R1K3 w - - 0 1 | c1c6 | 0",
            // cavalier e7 cloué par la tour e1 : il ne peut pas prendre le fou en f5 -> 0
            "4k3/4n3/8/8/8/3B4/8/4RK2 w - - 0 1 | d3f5 | 0",
            // même coup sans le clouage : Cxf5 gagne le fou -> 300
            "4k3/4n3/8/8/8/3B4/8/5K2 w - - 0 1 | d3f5 | 300",
            // le roi seul ne compte pas comme sacrifice
            "4k3/8/8/8/8/8/3p4/4K3 w - - 0 1 | e1d2 | 0"
    })
    void staticExchange(String fen, String uci, int expected) {
        assertEquals(expected, sacrificed(fen.trim(), uci.trim()));
    }

    /** Prise proposée à l'adversaire après le coup {@code uci}. */
    static String captureReply(String fen, String uci) {
        Board board = new Board();
        board.loadFromFen(fen);
        String before = board.getFen();
        Move move = board.legalMoves().stream().filter(m -> m.toString().equals(uci)).findFirst().orElseThrow();
        String reply = SacrificeDetector.captureReplyUci(board, move);
        assertEquals(before, board.getFen(), "la position ne doit pas être modifiée");
        return reply;
    }

    @Test
    void captureReplyIsTheCheapestCapture() {
        // Fxf7+ : seul le roi peut prendre
        assertEquals("e8f7", captureReply("r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 0 4", "c4f7"));
        // Dg5?? : le cavalier f3 prend
        assertEquals("f3g5", captureReply("rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 1 2", "d8g5"));
        // Txc6 : le pion b7 prend plutôt que le roi (pièce la moins chère)
        assertEquals("b7c6", captureReply("2k5/1p6/2n5/8/8/8/8/2R1K3 w - - 0 1", "c1c6"));
        // case non attaquée : pas de prise
        assertEquals(null, captureReply("rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2", "d1h5"));
        // pièce clouée : la prise serait illégale
        assertEquals(null, captureReply("4k3/4n3/8/8/8/3B4/8/4RK2 w - - 0 1", "d3f5"));
    }

    @Test
    void enPassantCaptureCountsThePawn() {
        // exd6 e.p. : le pion pris n'est pas sur d6 ; aucune reprise -> 0
        assertEquals(0, sacrificed("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1", "e5d6"));
        // même prise mais d6 défendu par un pion c7 : pion contre pion -> 0
        assertEquals(0, sacrificed("4k3/2p5/8/3pP3/8/8/8/4K3 w - d6 0 1", "e5d6"));
    }

    @Test
    void promotionOnAttackedSquare() {
        // e8=Q prise par la tour : la dame (900) est perdue mais le pion devient dame (+800) -> 100 perdu
        assertEquals(100, sacrificed("r6k/4P3/8/8/8/8/8/4K3 w - - 0 1", "e7e8q"));
        // promotion sur une case libre et sûre : rien de perdu
        assertEquals(0, sacrificed("7k/4P3/8/8/8/8/8/4K3 w - - 0 1", "e7e8q"));
    }

    @Test
    void values() {
        assertEquals(100, SacrificeDetector.value(PieceType.PAWN));
        assertEquals(300, SacrificeDetector.value(PieceType.KNIGHT));
        assertEquals(300, SacrificeDetector.value(PieceType.BISHOP));
        assertEquals(500, SacrificeDetector.value(PieceType.ROOK));
        assertEquals(900, SacrificeDetector.value(PieceType.QUEEN));
        assertEquals(0, SacrificeDetector.value(PieceType.KING));
        assertEquals(0, SacrificeDetector.value((PieceType) null));
    }

    @Test
    void nullsAreRejected() {
        Board board = new Board();
        Move move = board.legalMoves().getFirst();
        assertThrows(NullPointerException.class, () -> SacrificeDetector.sacrificedMaterial(null, move));
        assertThrows(NullPointerException.class, () -> SacrificeDetector.sacrificedMaterial(board, null));
    }
}
