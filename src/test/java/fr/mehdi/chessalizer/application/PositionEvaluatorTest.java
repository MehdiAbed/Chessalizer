package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.model.EngineScore;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PositionEvaluatorTest {

    static final String START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    /** Mat du lion : les Blancs sont matés. */
    static final String MATED = "rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3";
    static final String STALEMATE = "7k/5Q2/6K1/8/8/8/8/8 b - - 0 1";
    static final String KINGS_ONLY = "7k/8/8/8/8/8/8/K7 w - - 0 1";

    final List<String> calls = new ArrayList<>();

    PositionEvaluator evaluator(EngineScore score) {
        return new PositionEvaluator(fen -> {
            calls.add(fen);
            return score;
        }, new fr.mehdi.chessalizer.infrastructure.storage.InMemoryEvaluationCache());
    }

    @Test
    void usesEngineAndCapsScore() {
        assertEquals(1000, evaluator(EngineScore.cp(5000)).evaluate(START));
        assertEquals(1, calls.size());
    }

    @Test
    void sameFenIsEvaluatedOnceEvenWithOtherCounters() {
        var e = evaluator(EngineScore.cp(30));
        assertEquals(30, e.evaluate(START));
        assertEquals(30, e.evaluate(START.replace("0 1", "12 40")));
        assertEquals(1, calls.size());
    }

    @Test
    void sharedCacheAvoidsEngineCalls() {
        var cache = new fr.mehdi.chessalizer.infrastructure.storage.InMemoryEvaluationCache();
        cache.put(PositionEvaluator.key(START), 55);
        var e = new PositionEvaluator(fen -> {
            calls.add(fen);
            return EngineScore.cp(0);
        }, cache);
        assertEquals(55, e.evaluate(START));
        assertTrue(calls.isEmpty());
    }

    @Test
    void mateStalemateAndInsufficientMaterialSkipTheEngine() {
        var e = evaluator(EngineScore.cp(123));
        assertEquals(-EngineScore.CP_CAP, e.evaluate(MATED));
        assertEquals(0, e.evaluate(STALEMATE));
        assertEquals(0, e.evaluate(KINGS_ONLY));
        assertTrue(calls.isEmpty());
    }

    @Test
    void engineFailureIsNotCached() {
        int[] attempts = {0};
        var e = new PositionEvaluator(fen -> {
            if (attempts[0]++ == 0) throw new IllegalStateException("down");
            return EngineScore.cp(7);
        }, new fr.mehdi.chessalizer.infrastructure.storage.InMemoryEvaluationCache());
        assertThrows(IllegalStateException.class, () -> e.evaluate(START));
        assertEquals(7, e.evaluate(START));
    }

    @Test
    void keyKeepsEnPassantButDropsCounters() {
        assertEquals("8/8/8/8/8/8/8/K6k w - e3", PositionEvaluator.key("8/8/8/8/8/8/8/K6k w - e3 5 9"));
        assertThrows(IllegalArgumentException.class, () -> PositionEvaluator.key("8/8 w -"));
    }

    @Test
    void nullIsRejected() {
        assertThrows(NullPointerException.class, () -> evaluator(EngineScore.cp(0)).evaluate(null));
    }
}
