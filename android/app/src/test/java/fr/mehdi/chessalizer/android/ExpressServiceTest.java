package fr.mehdi.chessalizer.android;

import fr.mehdi.chessalizer.application.InvalidGameException;
import fr.mehdi.chessalizer.domain.model.EngineResult;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import fr.mehdi.chessalizer.domain.port.GameSource;
import fr.mehdi.chessalizer.domain.port.PlayerNotFoundException;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Assemblage de l'appli : le JSON produit doit avoir les champs que lit express.js (comme le serveur). */
public class ExpressServiceTest {

    /** Moteur factice : 0 cp, propose d2d4 aux Blancs et d7d5 aux Noirs. */
    static final ChessEngine ENGINE = new ChessEngine() {
        @Override
        public EngineScore evaluate(String fen) {
            return EngineScore.cp(0);
        }

        @Override
        public EngineResult analyse(String fen) {
            return new EngineResult(EngineScore.cp(0), fen.contains(" w ") ? "d2d4" : "d7d5");
        }
    };

    static String game(String white, String black, String result, String time, String moves) {
        return "[Event \"Live Chess\"]\n[Site \"Chess.com\"]\n[White \"" + white + "\"]\n[Black \"" + black + "\"]\n"
                + "[Result \"" + result + "\"]\n[UTCDate \"2026.11.13\"]\n[UTCTime \"" + time + "\"]\n"
                + "[WhiteElo \"1413\"]\n[BlackElo \"1403\"]\n[TimeControl \"180\"]\n"
                + "[Termination \"" + white + " won by resignation\"]\n"
                + "[Link \"https://www.chess.com/game/live/" + time.replace(":", "") + "\"]\n\n" + moves + " " + result + "\n\n";
    }

    /** Source factice : mois rangés comme chez Chess.com (la partie la plus récente en tête). */
    static final class FakeSource implements GameSource {
        final Map<YearMonth, String> months = new TreeMap<>();
        boolean exists = true;

        @Override
        public List<YearMonth> months(Username player) {
            if (!exists) throw new PlayerNotFoundException(player);
            return new ArrayList<>(months.keySet());
        }

        @Override
        public String monthPgn(Username player, YearMonth month) {
            return months.getOrDefault(month, "");
        }
    }

    final FakeSource source = new FakeSource();
    final ExpressService service = new ExpressService(ENGINE, source);

    @Test
    public void recentGamesNewestFirstWithTheFieldsTheUiReads() throws Exception {
        source.months.put(YearMonth.of(2026, 11),
                game("me_player", "late", "1-0", "20:00:00", "1. e4 e5 2. Nf3 Nc6")
                        + game("early", "me_player", "0-1", "08:00:00", "1. d4 d5")
                        + game("me_player", "noon", "1/2-1/2", "12:00:00", "1. e4 c5"));
        JSONArray games = new JSONArray(service.recent("{\"username\":\" Me_Player \",\"count\":2}"));
        assertEquals(2, games.length());
        JSONObject first = games.getJSONObject(0);
        assertEquals("late", first.getString("opponent"));
        assertEquals("WHITE", first.getString("color"));
        assertEquals("WIN", first.getString("outcome"));
        assertEquals("BLITZ", first.getString("timeClass"));
        assertEquals("2026-11-13", first.getString("date"));
        assertTrue(first.getString("pgn").contains("Nc6"));
        assertTrue(first.getString("link").startsWith("https://www.chess.com/game/live/"));
        assertFalse(first.getString("opening").isEmpty());
        assertEquals("noon", games.getJSONObject(1).getString("opponent"));
        assertEquals("DRAW", games.getJSONObject(1).getString("outcome"));
    }

    @Test
    public void unknownPlayerIsAnError() {
        source.exists = false;
        assertThrows(PlayerNotFoundException.class, () -> service.recent("{\"username\":\"nobody\"}"));
    }

    @Test
    public void analysisHasTheReviewFieldsAndReportsProgress() throws Exception {
        String pgn = game("me_player", "you", "1-0", "20:00:00", "1. e4 e5 2. d4");
        List<int[]> progress = new ArrayList<>();
        JSONObject a = new JSONObject(service.analyse(pgn, (done, total) -> progress.add(new int[]{done, total})));

        JSONArray moves = a.getJSONArray("moves");
        assertEquals(3, moves.length());
        JSONObject m1 = moves.getJSONObject(0);
        for (String field : new String[]{"ply", "color", "phase", "san", "book", "cpBefore", "cpAfter", "cpLoss",
                "classification", "fen", "uci", "bestUci", "bestSan"}) {
            assertTrue("champ " + field, m1.has(field));
        }
        assertEquals("e4", m1.getString("san"));
        assertEquals("e2e4", m1.getString("uci"));
        assertEquals("d4", m1.getString("bestSan"));
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", m1.getString("fen"));
        assertTrue(a.getString("finalFen").startsWith("rnbqkbnr/pppp1ppp/8/4p3/3PP3/8/PPP2PPP/RNBQKBNR b"));
        assertTrue(a.has("bookMoves"));
        assertNotNull(a.get("opening"));

        JSONObject h = a.getJSONObject("headers");
        assertEquals("me_player", h.getString("white"));
        assertEquals("1403", h.getString("blackElo"));
        assertEquals("1-0", h.getString("result"));
        assertEquals("2026.11.13", h.getString("date"));

        // 4 positions : départ + 3 demi-coups ; la progression monte jusqu'au total
        assertEquals(4, progress.size());
        assertEquals(1, progress.get(0)[0]);
        assertEquals(4, progress.get(3)[0]);
        for (int[] p : progress) assertEquals(4, p[1]);
    }

    @Test
    public void invalidGameIsAnError() {
        assertThrows(InvalidGameException.class, () -> service.analyse("1. e4 e5 2. Ke3", (d, t) -> { }));
    }

    @Test
    public void sameGameTwiceIsServedFromTheCacheWithoutProgress() throws Exception {
        String pgn = game("me_player", "you", "1-0", "20:00:00", "1. e4 e5");
        service.analyse(pgn, (d, t) -> { });
        List<Integer> calls = new ArrayList<>();
        service.analyse(pgn, (d, t) -> calls.add(d));
        assertTrue("analyse en cache : aucune recherche Stockfish", calls.isEmpty());
    }

    /** Avec le vrai Stockfish du PC (STOCKFISH_PATH) : vérifie le pilote UCI dans l'assemblage de l'appli. */
    @Test
    public void realStockfishWhenAvailable() throws Exception {
        String path = System.getenv("STOCKFISH_PATH");
        Assume.assumeTrue("STOCKFISH_PATH non défini", path != null && new File(path).isFile());
        var engine = new fr.mehdi.chessalizer.infrastructure.stockfish.StockfishEngine(
                new fr.mehdi.chessalizer.infrastructure.stockfish.StockfishProperties(path, 8, 1, 16));
        try {
            ExpressService real = new ExpressService(engine, source);
            JSONObject a = new JSONObject(real.analyse("1. f3 e5 2. g4 Qh4#", (d, t) -> { }));
            // 2. g4 est dans la base (Barnes Opening: Fool's Mate) : on vérifie le moteur sur le mat en 1
            JSONObject mate = a.getJSONArray("moves").getJSONObject(3);
            assertEquals("Qh4#", mate.getString("san"));
            assertEquals("d8h4", mate.getString("bestUci"));
            assertEquals("Qh4#", mate.getString("bestSan"));
        } finally {
            engine.close();
        }
    }
}
