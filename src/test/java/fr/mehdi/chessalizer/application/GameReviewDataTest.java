package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.model.EngineResult;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.model.GameAnalysis;
import fr.mehdi.chessalizer.domain.model.PlyReview;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Données de revue coup par coup renvoyées par l'analyse : positions, coups UCI, meilleurs coups. */
class GameReviewDataTest {

    final AtomicInteger searches = new AtomicInteger();

    /** Moteur factice qui propose toujours d2d4 aux Blancs et d7d5 aux Noirs (légaux en début de partie). */
    ChessEngine engine = new ChessEngine() {
        @Override
        public EngineScore evaluate(String fen) {
            return EngineScore.cp(0);
        }

        @Override
        public EngineResult analyse(String fen) {
            searches.incrementAndGet();
            return new EngineResult(EngineScore.cp(0), fen.contains(" w ") ? "d2d4" : "d7d5");
        }
    };

    GameAnalyzer analyzer() {
        return new GameAnalyzer(engine, GameAnalyzerTest.NO_BOOK);
    }

    @Test
    void eachMoveHasItsPositionMoveAndBestMove() {
        GameAnalysis a = analyzer().analyze("1. e4 e5 2. d4");
        List<PlyReview> reviews = a.reviews();
        assertEquals(3, reviews.size());

        assertEquals(1, reviews.get(0).ply());
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", reviews.get(0).fenBefore());
        assertEquals("e2e4", reviews.get(0).uci());
        assertEquals("d2d4", reviews.get(0).bestUci());
        assertEquals("d4", reviews.get(0).bestSan());
        assertFalse(reviews.get(0).playedBest());

        assertEquals("e7e5", reviews.get(1).uci());
        assertEquals("d5", reviews.get(1).bestSan());

        assertEquals("d2d4", reviews.get(2).uci());
        assertTrue(reviews.get(2).playedBest(), "3. d4 était le coup proposé");
        assertTrue(a.finalFen().startsWith("rnbqkbnr/pppp1ppp/8/4p3/3PP3/8/PPP2PPP/RNBQKBNR b"));
    }

    @Test
    void mateHasNoBestMove() {
        GameAnalysis a = analyzer().analyze("1. f3 e5 2. g4 Qh4#");
        assertEquals(4, a.reviews().size());
        assertTrue(a.finalFen().contains(" w "), "Blancs matés, au trait");
    }

    @Test
    void sameGameIsServedFromTheCache() {
        GameAnalyzer analyzer = analyzer();
        GameAnalysis first = analyzer.analyze("1. e4 e5 2. Nf3");
        int calls = searches.get();
        GameAnalysis second = analyzer.analyze("[Event \"autre en-tête\"]\n\n1. e4 {commentaire} e5 2. Nf3 *");
        assertSame(first, second, "mêmes coups : même analyse");
        assertEquals(calls, searches.get(), "aucune recherche Stockfish de plus");
        analyzer.analyze("1. e4 e5 2. Nc3");
        assertTrue(searches.get() > calls, "autre partie : nouvelle analyse");
    }

    @Test
    void cacheIsBounded() {
        GameAnalyzer analyzer = analyzer();
        GameAnalysis first = analyzer.analyze("1. a3");
        String[] openings = {"a4", "b3", "b4", "c3", "c4", "d3", "d4", "e3", "e4", "f3", "f4", "g3", "g4", "h3", "h4",
                "Na3", "Nc3", "Nf3", "Nh3", "Ng1"};
        for (int i = 0; i < GameAnalyzer.CACHE_SIZE; i++) analyzer.analyze("1. " + openings[i % 19]
                + (i >= 19 ? " e5" : ""));
        int calls = searches.get();
        analyzer.analyze("1. a3");
        assertTrue(searches.get() > calls, "la plus ancienne analyse a été oubliée");
        assertFalse(first == analyzer.analyze("1. b4 e5"), "contrôle : autre partie");
    }

    @Test
    void plyReviewValidation() {
        assertNull(new PlyReview(1, "f", "e2e4", null, null).bestUci());
        assertFalse(new PlyReview(1, "f", "e2e4", null, null).playedBest());
        assertThrows(IllegalArgumentException.class, () -> new PlyReview(0, "f", "e2e4", null, null));
        assertThrows(IllegalArgumentException.class, () -> new PlyReview(1, "f", "e4", null, null));
        assertThrows(IllegalArgumentException.class, () -> new PlyReview(1, "f", "e2e4", "x", null));
        assertThrows(NullPointerException.class, () -> new PlyReview(1, null, "e2e4", null, null));
    }

    @Test
    void reviewsMustMatchMoves() {
        var move = analyzer().analyze("1. e4 e5").moves();
        assertThrows(IllegalArgumentException.class,
                () -> new GameAnalysis(null, move, List.of(), List.of(new PlyReview(1, "f", "e2e4", null, null)), null));
        assertTrue(new GameAnalysis(null, move).reviews().isEmpty(), "sans données de revue : accepté");
    }
}
