package fr.mehdi.chessalizer.application;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveConversionException;
import com.github.bhlangonijr.chesslib.move.MoveList;
import fr.mehdi.chessalizer.domain.model.AnalyzedMove;
import fr.mehdi.chessalizer.domain.model.BrilliantRule;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.model.GameAnalysis;
import fr.mehdi.chessalizer.domain.model.GamePhase;
import fr.mehdi.chessalizer.domain.model.MoveEvaluation;
import fr.mehdi.chessalizer.domain.model.Opening;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import fr.mehdi.chessalizer.domain.port.OpeningBook;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** Analyse une partie PGN coup par coup avec un moteur d'échecs et une base d'ouvertures. */
@Service
public class GameAnalyzer {

    private final ChessEngine engine;
    private final OpeningBook book;

    public GameAnalyzer(ChessEngine engine, OpeningBook book) {
        this.engine = engine;
        this.book = book;
    }

    public GameAnalysis analyze(String pgn) {
        List<String> sans = PgnParser.extractSanMoves(pgn);
        if (sans.isEmpty()) throw new InvalidGameException("Aucun coup trouvé dans le PGN");

        List<Move> moves = toMoves(sans);

        Board board = new Board();
        List<Integer> scores = new ArrayList<>(moves.size() + 1);
        List<GamePhase> phases = new ArrayList<>(moves.size());
        List<Boolean> bookFlags = new ArrayList<>(moves.size());
        List<Integer> sacrifices = new ArrayList<>(moves.size());
        scores.add(evaluate(board));

        boolean inBook = true;
        GamePhase phase = GamePhase.OPENING;
        Opening opening = null;

        for (int i = 0; i < moves.size(); i++) {
            // chesslib peut "deviner" un coup illégal (ex. 1. e5 -> e2e5) : on vérifie contre les coups légaux
            Move move = moves.get(i);
            if (!board.legalMoves().contains(move)) {
                throw new InvalidGameException("Coup illégal au demi-coup " + (i + 1) + " : " + sans.get(i));
            }
            sacrifices.add(SacrificeDetector.sacrificedMaterial(board, move));
            if (!board.doMove(move, true)) {
                throw new InvalidGameException("Coup illégal au demi-coup " + (i + 1) + " : " + sans.get(i));
            }
            String fen = board.getFen();

            // Une fois sortie de la théorie, la partie n'y revient pas
            inBook = inBook && book.contains(fen);
            if (inBook) {
                opening = book.name(fen).orElse(opening);
            }
            phase = GamePhase.of(inBook, MaterialCounter.of(board)).atLeast(phase);

            bookFlags.add(inBook);
            phases.add(phase);
            scores.add(evaluate(board));
        }

        List<AnalyzedMove> result = new ArrayList<>(moves.size());
        for (int i = 0; i < moves.size(); i++) {
            int cpBefore = scores.get(i);        // trait au joueur qui va jouer
            int cpAfter = -scores.get(i + 1);    // trait à l'adversaire : on inverse
            var evaluation = new MoveEvaluation(i + 1, sans.get(i), cpBefore, cpAfter);
            boolean brilliant = !bookFlags.get(i) && BrilliantRule.isBrilliant(sacrifices.get(i), cpBefore, cpAfter);
            result.add(AnalyzedMove.of(evaluation, phases.get(i), bookFlags.get(i), brilliant));
        }
        return new GameAnalysis(opening, result);
    }

    private static List<Move> toMoves(List<String> sans) {
        MoveList moveList = new MoveList();
        try {
            moveList.loadFromSan(String.join(" ", sans));
        } catch (MoveConversionException | IllegalArgumentException e) {
            int bad = firstUnreadableMove(sans);
            throw new InvalidGameException("Coup illégal ou invalide au demi-coup " + (bad + 1) + " : " + sans.get(bad));
        }
        if (moveList.size() != sans.size()) {
            throw new InvalidGameException("Impossible de lire tous les coups du PGN");
        }
        return moveList;
    }

    /** Index du premier coup que chesslib ne sait pas lire (appelé seulement en cas d'erreur). */
    private static int firstUnreadableMove(List<String> sans) {
        for (int i = 1; i <= sans.size(); i++) {
            try {
                new MoveList().loadFromSan(String.join(" ", sans.subList(0, i)));
            } catch (MoveConversionException | IllegalArgumentException e) {
                return i - 1;
            }
        }
        return sans.size() - 1;
    }

    /** Évaluation du point de vue du camp au trait, en centipions bornés. */
    private int evaluate(Board board) {
        if (board.isMated()) return -EngineScore.CP_CAP;
        if (board.isStaleMate() || board.isDraw()) return 0;
        return engine.evaluate(board.getFen()).toCentipawns();
    }
}
