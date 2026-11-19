package fr.mehdi.chessalizer.android;

import fr.mehdi.chessalizer.application.PgnGame;
import fr.mehdi.chessalizer.application.PgnSplitter;
import fr.mehdi.chessalizer.domain.model.TheoryMove;
import fr.mehdi.chessalizer.domain.model.AnalyzedMove;
import fr.mehdi.chessalizer.domain.model.GameAnalysis;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.MoveEvaluation;
import fr.mehdi.chessalizer.domain.model.PlyReview;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * JSON envoyé à la page express : mêmes champs que les réponses du serveur
 * ({@code LibraryController.GameResponse} et {@code AnalysisController.AnalysisResponse}),
 * pour que express.js fonctionne à l'identique dans le navigateur et dans l'appli.
 */
final class ExpressJson {

    private ExpressJson() {
    }

    static JSONArray games(List<ImportedGame> games) throws JSONException {
        JSONArray array = new JSONArray();
        for (ImportedGame g : games) {
            JSONObject o = new JSONObject();
            o.put("date", g.date() == null ? JSONObject.NULL : g.date().toString());
            o.put("color", g.color().name());
            o.put("opponent", g.opponent());
            o.put("outcome", g.outcome().name());
            o.put("timeClass", g.timeClass().name());
            o.put("eco", g.findOpening().map(op -> (Object) op.eco()).orElse(JSONObject.NULL));
            o.put("opening", g.findOpening().map(op -> op.name()).orElse(ImportedGame.UNKNOWN_FAMILY));
            o.put("bookPlies", g.bookPlies());
            o.put("link", nullable(g.link()));
            o.put("pgn", g.pgn());
            array.put(o);
        }
        return array;
    }

    static JSONObject analysis(GameAnalysis analysis, String pgn) throws JSONException {
        JSONObject o = new JSONObject();
        if (analysis.opening() == null) {
            o.put("opening", JSONObject.NULL);
        } else {
            o.put("opening", new JSONObject().put("eco", analysis.opening().eco()).put("name", analysis.opening().name()));
        }
        o.put("bookMoves", analysis.bookMoves());
        JSONArray moves = new JSONArray();
        for (int i = 0; i < analysis.moves().size(); i++) {
            PlyReview review = analysis.reviews().isEmpty() ? null : analysis.reviews().get(i);
            moves.put(move(analysis.moves().get(i), review));
        }
        o.put("moves", moves);
        o.put("criticalSequences", new JSONArray());   // non utilisées par la revue express
        o.put("finalFen", nullable(analysis.finalFen()));
        o.put("headers", headers(pgn));
        JSONArray theory = new JSONArray();                // coups théoriques à la sortie (leçon d'ouverture)
        for (TheoryMove t : analysis.theoryAtExit()) theory.put(new JSONObject().put("san", t.san()).put("uci", t.uci()));
        o.put("theory", theory);
        return o;
    }

    private static JSONObject move(AnalyzedMove move, PlyReview review) throws JSONException {
        MoveEvaluation e = move.evaluation();
        return new JSONObject()
                .put("ply", e.ply())
                .put("color", move.color().name())
                .put("phase", move.phase() == null ? JSONObject.NULL : move.phase().name())
                .put("san", e.san())
                .put("book", move.book())
                .put("cpBefore", e.cpBefore())
                .put("cpAfter", e.cpAfter())
                .put("cpLoss", e.cpLoss())
                .put("classification", move.classification() == null ? JSONObject.NULL : move.classification().name())
                .put("fen", review == null ? JSONObject.NULL : review.fenBefore())
                .put("uci", review == null ? JSONObject.NULL : review.uci())
                .put("bestUci", review == null ? JSONObject.NULL : nullable(review.bestUci()))
                .put("bestSan", review == null ? JSONObject.NULL : nullable(review.bestSan()));
    }

    static JSONObject headers(String pgn) throws JSONException {
        List<PgnGame> games = PgnSplitter.split(pgn);
        JSONObject o = new JSONObject();
        if (games.isEmpty()) return o;
        PgnGame h = games.get(0);
        o.put("white", nullable(h.header("White")));
        o.put("black", nullable(h.header("Black")));
        o.put("whiteElo", nullable(h.header("WhiteElo")));
        o.put("blackElo", nullable(h.header("BlackElo")));
        o.put("result", nullable(h.header("Result")));
        o.put("date", nullable(h.header("UTCDate") != null ? h.header("UTCDate") : h.header("Date")));
        o.put("timeControl", nullable(h.header("TimeControl")));
        o.put("termination", nullable(h.header("Termination")));
        o.put("link", nullable(h.header("Link")));
        return o;
    }

    private static Object nullable(Object value) {
        return value == null ? JSONObject.NULL : value;
    }
}
