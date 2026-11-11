package fr.mehdi.chessalizer.infrastructure.stockfish;

import fr.mehdi.chessalizer.domain.model.EngineScore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UciParserTest {

    @Test
    void centipawnScore() {
        assertEquals(Optional.of(EngineScore.cp(34)), UciParser.parseScore(
                "info depth 18 seldepth 24 multipv 1 score cp 34 nodes 123 nps 1000 pv e2e4 e7e5"));
    }

    @Test
    void negativeCentipawnScore() {
        assertEquals(Optional.of(EngineScore.cp(-120)), UciParser.parseScore("info depth 5 score cp -120 pv a2a3"));
    }

    @Test
    void positiveMate() {
        assertEquals(Optional.of(EngineScore.mate(3)), UciParser.parseScore("info depth 20 score mate 3 pv d1h5"));
    }

    @Test
    void negativeMate() {
        assertEquals(Optional.of(EngineScore.mate(-2)), UciParser.parseScore("info depth 20 score mate -2"));
    }

    @Test
    void mateZero() {
        assertEquals(Optional.of(EngineScore.mate(0)), UciParser.parseScore("info depth 0 score mate 0"));
    }

    @Test
    void scoreAtEndOfLine() {
        assertEquals(Optional.of(EngineScore.cp(7)), UciParser.parseScore("info score cp 7"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "info depth 18 score cp 34 lowerbound nodes 1",
            "info depth 18 score cp 34 upperbound nodes 1",
            "info depth 1 currmove e2e4 currmovenumber 1",
            "info string NNUE evaluation enabled",
            "bestmove e2e4 ponder e7e5",
            "uciok",
            "info score",
            "info score cp",
            "info score cp abc",
            "info score wdl 500",
            "  info score cp 10",
            "information score cp 10"
    })
    void linesWithoutUsableScore(String line) {
        assertTrue(UciParser.parseScore(line).isEmpty(), line);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void nullOrEmptyLine(String line) {
        assertTrue(UciParser.parseScore(line).isEmpty());
    }

    @Test
    void bestMoveParsing() {
        assertEquals(Optional.of("e2e4"), UciParser.parseBestMove("bestmove e2e4 ponder e7e5"));
        assertEquals(Optional.of("e1g1"), UciParser.parseBestMove("bestmove e1g1"));
        assertEquals(Optional.of("e7e8q"), UciParser.parseBestMove("bestmove e7e8q"));
        assertEquals(Optional.of("e7e8q"), UciParser.parseBestMove("bestmove E7E8Q"));
        assertTrue(UciParser.parseBestMove("bestmove (none)").isEmpty(), "mat ou pat");
        assertTrue(UciParser.parseBestMove("bestmove").isEmpty());
        assertTrue(UciParser.parseBestMove("info depth 1 pv e2e4").isEmpty());
        assertTrue(UciParser.parseBestMove(null).isEmpty());
    }

    @Test
    void bestMoveDetection() {
        assertTrue(UciParser.isBestMove("bestmove e2e4 ponder e7e5"));
        assertTrue(UciParser.isBestMove("bestmove (none)"));
        assertFalse(UciParser.isBestMove("info depth 1 score cp 1"));
        assertFalse(UciParser.isBestMove(""));
        assertFalse(UciParser.isBestMove(null));
    }
}
