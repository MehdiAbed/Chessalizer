package fr.mehdi.chessalizer.web;

import fr.mehdi.chessalizer.application.GameAnalyzer;
import fr.mehdi.chessalizer.application.InvalidGameException;
import fr.mehdi.chessalizer.domain.model.AnalyzedMove;
import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.GameAnalysis;
import fr.mehdi.chessalizer.domain.model.GamePhase;
import fr.mehdi.chessalizer.domain.model.MoveClassification;
import fr.mehdi.chessalizer.domain.model.Opening;
import fr.mehdi.chessalizer.infrastructure.stockfish.EngineException;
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
        return AnalysisResponse.from(analyzer.analyze(pgn));
    }

    @ExceptionHandler(InvalidGameException.class)
    ProblemDetail invalidGame(InvalidGameException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(EngineException.class)
    ProblemDetail engineUnavailable(EngineException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    /** {@code opening} vaut null si aucune ouverture nommée n'a été reconnue. */
    public record AnalysisResponse(Opening opening, int bookMoves, List<MoveResponse> moves) {
        static AnalysisResponse from(GameAnalysis analysis) {
            return new AnalysisResponse(analysis.opening(), analysis.bookMoves(),
                    analysis.moves().stream().map(MoveResponse::from).toList());
        }
    }

    public record MoveResponse(int ply, Color color, GamePhase phase, String san, boolean book,
                               int cpBefore, int cpAfter, int cpLoss, MoveClassification classification) {
        static MoveResponse from(AnalyzedMove move) {
            var e = move.evaluation();
            return new MoveResponse(e.ply(), move.color(), move.phase(), e.san(), move.book(),
                    e.cpBefore(), e.cpAfter(), e.cpLoss(), move.classification());
        }
    }
}
