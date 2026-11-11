package fr.mehdi.chessalizer.domain.service;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.Deviation;
import fr.mehdi.chessalizer.domain.model.GameOutcome;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.infrastructure.openings.LichessOpeningBook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeviationFinderTest {

    private static OpeningClassifier classifier;
    private static DeviationFinder finder;

    @BeforeAll
    static void load() {
        var book = new LichessOpeningBook();
        classifier = new OpeningClassifier(book);
        finder = new DeviationFinder(book);
    }

    /** Partie importée comme le ferait GameLibrary (ouverture et demi-coups théoriques calculés). */
    static ImportedGame game(Color color, String moves) {
        String pgn = "[White \"a\"]\n[Black \"b\"]\n[Result \"1-0\"]\n\n" + moves + " 1-0";
        var c = classifier.classify(PgnParser.extractSanMoves(pgn));
        return new ImportedGame("https://x/1", LocalDate.of(2024, 5, 1), color, "opp", GameOutcome.LOSS,
                TimeClass.BLITZ, c.opening(), c.bookPlies(), pgn);
    }

    @Test
    void blackLeavesTheoryInPhilidor() {
        // 1. e4 e5 2. Nf3 d6 3. d4 : position théorique ; 3... Qe7 n'est pas dans la base
        Deviation d = finder.find(game(Color.BLACK, "1. e4 e5 2. Nf3 d6 3. d4 Qe7 4. dxe5")).orElseThrow();
        assertEquals(6, d.ply());
        assertEquals("3…", d.moveNumber());
        assertEquals("Qe7", d.san());
        assertEquals("1. e4 e5 2. Nf3 d6 3. d4", d.line());
        assertEquals("Philidor Defense", d.family());
        assertTrue(d.theoryMoves().contains("exd4"), d.theoryMoves().toString());
        assertTrue(d.theoryMoves().contains("Nf6"), d.theoryMoves().toString());
        assertFalse(d.theoryMoves().contains("Qe7"));
        assertEquals(Color.BLACK, d.color());
        assertEquals(GameOutcome.LOSS, d.outcome());
        assertEquals(TimeClass.BLITZ, d.timeClass());
        assertEquals("https://x/1", d.link());
        assertEquals("d8e7", d.uci());
        assertEquals(d.theoryMoves().size(), d.theoryUci().size());
        assertEquals("e5d4", d.theoryUci().get(d.theoryMoves().indexOf("exd4")), "même ordre que theoryMoves");
        assertEquals("g8f6", d.theoryUci().get(d.theoryMoves().indexOf("Nf6")));
        assertTrue(d.fenBefore().contains(" b "), "trait aux Noirs avant le coup");
        assertTrue(d.fenAfter().contains(" w "), "trait aux Blancs après le coup");
    }

    @Test
    void opponentLeavingTheoryIsNotYourDeviation() {
        // 3. Qe2 (Blancs) sort de la théorie : si je suis les Noirs, ce n'est pas ma faute
        assertTrue(finder.find(game(Color.BLACK, "1. e4 e5 2. Nf3 d6 3. Qe2 Nf6")).isEmpty());
        assertTrue(finder.find(game(Color.WHITE, "1. e4 e5 2. Nf3 d6 3. Qe2 Nf6")).isPresent());
    }

    @Test
    void gameEndingInsideTheoryHasNoDeviation() {
        assertTrue(finder.find(game(Color.WHITE, "1. e4 e5 2. Nf3")).isEmpty());
    }

    @Test
    void bongcloudIsTheory() {
        // 2. Ke2 a un nom dans la base Lichess (Bongcloud) : ce n'est pas une sortie de théorie
        assertTrue(finder.find(game(Color.WHITE, "1. e4 e5 2. Ke2")).isEmpty());
    }

    @Test
    void whiteExitInItalianGame() {
        Deviation d = finder.find(game(Color.WHITE, "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. Ke2 Nf6")).orElseThrow();
        assertEquals("Ke2", d.san());
        assertEquals(7, d.ply());
        assertEquals("4.", d.moveNumber());
        assertEquals("1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5", d.line());
        assertEquals("Italian Game", d.family());
        assertTrue(d.theoryMoves().contains("c3"), d.theoryMoves().toString());
        assertTrue(d.theoryMoves().contains("O-O"), d.theoryMoves().toString());
        assertEquals(d.theoryMoves().stream().sorted().toList(), d.theoryMoves(), "triés");
        assertEquals("e1e2", d.uci());
        assertEquals("e1g1", d.theoryUci().get(d.theoryMoves().indexOf("O-O")), "le roque est un coup du roi");
    }

    @Test
    void unreadablePgnGivesNothing() {
        var g = new ImportedGame("", null, Color.WHITE, "o", GameOutcome.WIN, TimeClass.BLITZ, null, 0,
                "1. e4 (unclosed");
        assertTrue(finder.find(g).isEmpty());
    }

    @Test
    void illegalExitMoveGivesNothing() {
        var g = new ImportedGame("", null, Color.WHITE, "o", GameOutcome.WIN, TimeClass.BLITZ, null, 2,
                "1. e4 e5 2. Ke7");
        assertTrue(finder.find(g).isEmpty());
    }

    @Test
    void formatLine() {
        assertEquals("", DeviationFinder.formatLine(List.of()));
        assertEquals("1. e4", DeviationFinder.formatLine(List.of("e4")));
        assertEquals("1. e4 e5", DeviationFinder.formatLine(List.of("e4", "e5")));
        assertEquals("1. e4 e5 2. Nf3", DeviationFinder.formatLine(List.of("e4", "e5", "Nf3")));
    }

    @Test
    void nullIsRejected() {
        assertThrows(NullPointerException.class, () -> finder.find(null));
    }
}
