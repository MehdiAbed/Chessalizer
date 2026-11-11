package fr.mehdi.chessalizer.infrastructure.stockfish;

import fr.mehdi.chessalizer.domain.model.EngineScore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StockfishEngineTest {

    @Test
    void missingExecutableGivesClearError() {
        try (var engine = new StockfishEngine(new StockfishProperties("introuvable-stockfish-xyz", 1, 1, 16))) {
            var e = assertThrows(EngineException.class,
                    () -> engine.evaluate("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"));
            assertTrue(e.getMessage().contains("chessalizer.stockfish.path"));
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void blankFenIsRejected(String fen) {
        try (var engine = new StockfishEngine(new StockfishProperties("stockfish", 1, 1, 16))) {
            assertThrows(IllegalArgumentException.class, () -> engine.evaluate(fen));
        }
    }

    @Test
    void closeWithoutStartIsSafe() {
        var engine = new StockfishEngine(new StockfishProperties("stockfish", 1, 1, 16));
        engine.close();
        engine.close();
    }

    /** Tests avec le vrai moteur : lancés seulement si STOCKFISH_PATH est défini. */
    @Test
    @EnabledIfEnvironmentVariable(named = "STOCKFISH_PATH", matches = ".+")
    void realEngineFindsMateInOne() {
        try (var engine = realEngine()) {
            // Blancs jouent Qh5xf7# (mat du berger)
            EngineScore score = engine.evaluate("r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4");
            assertEquals(EngineScore.mate(1), score);
            // la même recherche donne le coup qui mate
            var result = engine.analyse("r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4");
            assertEquals("h5f7", result.bestMoveUci());
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "STOCKFISH_PATH", matches = ".+")
    void realEngineStartPositionIsBalancedAndReusable() {
        try (var engine = realEngine()) {
            String start = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
            for (int i = 0; i < 2; i++) {
                EngineScore score = engine.evaluate(start);
                assertEquals(EngineScore.Kind.CP, score.kind());
                assertTrue(Math.abs(score.value()) < 100, "score = " + score);
            }
        }
    }

    private static StockfishEngine realEngine() {
        return new StockfishEngine(new StockfishProperties(System.getenv("STOCKFISH_PATH"), 10, 1, 16));
    }
}
