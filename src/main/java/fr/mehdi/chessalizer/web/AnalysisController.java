package fr.mehdi.chessalizer.web;

import fr.mehdi.chessalizer.application.GameAnalyzer;
import fr.mehdi.chessalizer.application.InvalidGameException;
import fr.mehdi.chessalizer.domain.model.TheoryMove;
import fr.mehdi.chessalizer.domain.model.AnalyzedMove;
import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.GameAnalysis;
import fr.mehdi.chessalizer.domain.model.GamePhase;
import fr.mehdi.chessalizer.domain.model.MoveClassification;
import fr.mehdi.chessalizer.domain.model.Opening;
import fr.mehdi.chessalizer.domain.model.PlyReview;
import fr.mehdi.chessalizer.application.PgnSplitter;
import fr.mehdi.chessalizer.domain.port.EngineUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class AnalysisController {

    private final GameAnalyzer analyzer;

    public AnalysisController(GameAnalyzer analyzer) {
        this.analyzer = analyzer;
    }

    /** Analyse une partie envoyée en PGN brut (Content-Type: text/plain). */
    @PostMapping(path = "/api/analysis", consumes = MediaType.TEXT_PLAIN_VALUE)
    public AnalysisResponse analyze(@RequestBody String pgn) {
        return AnalysisResponse.from(analyzer.analyze(pgn), GameHeaders.of(pgn));
    }

    @ExceptionHandler(InvalidGameException.class)
    ProblemDetail invalidGame(InvalidGameException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(EngineUnavailableException.class)
    ProblemDetail engineUnavailable(EngineUnavailableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    /** {@code opening} vaut null si aucune ouverture nommée n'a été reconnue. */
    /** {@code criticalSequences} : les séquences critiques des deux camps, dans l'ordre de la partie. */
    /**
     * {@code finalFen} : position après le dernier coup ; {@code headers} : joueurs, Elo, résultat…
     * Tout ce qu'il faut pour une revue coup par coup (web ou future appli Android).
     */
    /** {@code theory} : coups qui restaient dans la théorie à la place du premier coup hors théorie (leçon d'ouverture). */
    public record AnalysisResponse(Opening opening, int bookMoves, List<MoveResponse> moves,
                                   List<CriticalSequenceResponse> criticalSequences, String finalFen,
                                   GameHeaders headers, List<TheoryMove> theory) {
        static AnalysisResponse from(GameAnalysis analysis, GameHeaders headers) {
            List<MoveResponse> moves = new java.util.ArrayList<>();
            for (int i = 0; i < analysis.moves().size(); i++) {
                PlyReview review = analysis.reviews().isEmpty() ? null : analysis.reviews().get(i);
                moves.add(MoveResponse.from(analysis.moves().get(i), review));
            }
            return new AnalysisResponse(analysis.opening(), analysis.bookMoves(), moves,
                    analysis.criticalSequences().stream().map(CriticalSequenceResponse::from).toList(),
                    analysis.finalFen(), headers, analysis.theoryAtExit());
        }
    }

    /**
     * Un coup pour la revue : {@code fen} est la position avant le coup, {@code uci} le coup joué,
     * {@code bestUci} / {@code bestSan} le meilleur coup du moteur dans cette position (null si inconnu).
     */
    public record MoveResponse(int ply, Color color, GamePhase phase, String san, boolean book,
                               int cpBefore, int cpAfter, int cpLoss, MoveClassification classification,
                               String fen, String uci, String bestUci, String bestSan) {
        static MoveResponse from(AnalyzedMove move, PlyReview review) {
            var e = move.evaluation();
            return new MoveResponse(e.ply(), move.color(), move.phase(), e.san(), move.book(),
                    e.cpBefore(), e.cpAfter(), e.cpLoss(), move.classification(),
                    review == null ? null : review.fenBefore(), review == null ? null : review.uci(),
                    review == null ? null : review.bestUci(), review == null ? null : review.bestSan());
        }
    }

    /** En-têtes utiles du PGN (null si absents). */
    public record GameHeaders(String white, String black, String whiteElo, String blackElo, String result,
                              String date, String timeControl, String termination, String link) {
        static GameHeaders of(String pgn) {
            var games = PgnSplitter.split(pgn);
            if (games.isEmpty()) return new GameHeaders(null, null, null, null, null, null, null, null, null);
            var h = games.getFirst();
            String date = h.header("UTCDate") != null ? h.header("UTCDate") : h.header("Date");
            return new GameHeaders(h.header("White"), h.header("Black"), h.header("WhiteElo"), h.header("BlackElo"),
                    h.header("Result"), date, h.header("TimeControl"), h.header("Termination"), h.header("Link"));
        }
    }
}
