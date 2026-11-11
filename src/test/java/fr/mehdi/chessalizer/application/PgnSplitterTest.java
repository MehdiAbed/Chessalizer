package fr.mehdi.chessalizer.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PgnSplitterTest {

    static final String TWO_GAMES = """
            [Event "Live Chess"]
            [White "alice"]
            [Black "bob"]
            [Result "1-0"]
            [Link "https://www.chess.com/game/live/1"]

            1. e4 {[%clk 0:03:00]} 1... e5 {[%clk 0:03:00]} 2. Qh5 Nc6 3. Bc4 Nf6 4. Qxf7# 1-0

            [Event "Live Chess"]
            [White "bob"]
            [Black "alice"]
            [Result "1/2-1/2"]

            1. d4 d5
            2. c4 1/2-1/2
            """;

    @Test
    void splitsGamesAndReadsHeaders() {
        List<PgnGame> games = PgnSplitter.split(TWO_GAMES);
        assertEquals(2, games.size());
        assertEquals("alice", games.get(0).header("White"));
        assertEquals("1-0", games.get(0).header("Result"));
        assertEquals("https://www.chess.com/game/live/1", games.get(0).header("Link"));
        assertEquals("bob", games.get(1).header("White"));
        assertNull(games.get(1).header("Link"));
    }

    @Test
    void movetextIsJoinedOnOneLine() {
        PgnGame second = PgnSplitter.split(TWO_GAMES).get(1);
        assertEquals("1. d4 d5 2. c4 1/2-1/2", second.movetext());
    }

    @Test
    void rawContainsOnlyItsOwnGame() {
        List<PgnGame> games = PgnSplitter.split(TWO_GAMES);
        assertTrue(games.get(0).raw().contains("Qxf7#"));
        assertTrue(!games.get(0).raw().contains("2. c4"));
        assertTrue(games.get(1).raw().startsWith("[Event"));
        assertTrue(games.get(1).raw().endsWith("1/2-1/2\n"));
    }

    @Test
    void singleGameWithoutHeaders() {
        List<PgnGame> games = PgnSplitter.split("1. e4 e5 *");
        assertEquals(1, games.size());
        assertTrue(games.getFirst().headers().isEmpty());
        assertEquals("1. e4 e5 *", games.getFirst().movetext());
    }

    @Test
    void headersOnlyGameIsKeptWithEmptyMoves() {
        List<PgnGame> games = PgnSplitter.split("[White \"a\"]\n[Black \"b\"]\n");
        assertEquals(1, games.size());
        assertEquals("", games.getFirst().movetext());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "\n", "\r\n\r\n", "   "})
    void emptyInputGivesNoGame(String pgn) {
        assertTrue(PgnSplitter.split(pgn).isEmpty());
    }

    @Test
    void windowsLineEndings() {
        String pgn = TWO_GAMES.replace("\n", "\r\n");
        List<PgnGame> games = PgnSplitter.split(pgn);
        assertEquals(2, games.size());
        assertEquals("1. d4 d5 2. c4 1/2-1/2", games.get(1).movetext());
    }

    @Test
    void headerValueWithQuotesAndBrackets() {
        PgnGame g = PgnSplitter.split("[Event \"Club [A] \"open\"\"]\n\n1. e4 *").getFirst();
        assertEquals("Club [A] \"open\"", g.header("Event"));
    }

    @Test
    void manyGames() {
        String one = "[White \"a\"]\n\n1. e4 *\n\n";
        assertEquals(500, PgnSplitter.split(one.repeat(500)).size());
    }

    @Test
    void headersAreImmutable() {
        PgnGame g = PgnSplitter.split(TWO_GAMES).getFirst();
        assertThrows(UnsupportedOperationException.class, () -> g.headers().put("x", "y"));
    }

    @Test
    void nullIsRejected() {
        assertThrows(NullPointerException.class, () -> PgnSplitter.split(null));
        assertThrows(NullPointerException.class, () -> new PgnGame(null, "", ""));
    }
}
