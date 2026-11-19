package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.service.PgnParser;

import fr.mehdi.chessalizer.domain.service.MaterialCounter;

import fr.mehdi.chessalizer.domain.service.SacrificeDetector;
import fr.mehdi.chessalizer.domain.service.CriticalSequenceFinder;
import fr.mehdi.chessalizer.domain.service.Moves;
import fr.mehdi.chessalizer.domain.service.DeviationFinder;
import fr.mehdi.chessalizer.domain.model.TheoryMove;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveConversionException;
import com.github.bhlangonijr.chesslib.move.MoveList;
import fr.mehdi.chessalizer.domain.model.AnalyzedMove;
import fr.mehdi.chessalizer.domain.model.BrilliantRule;
import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.CriticalSequence;
import fr.mehdi.chessalizer.domain.model.EngineResult;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.model.EvaluatedPly;
import fr.mehdi.chessalizer.domain.model.GameAnalysis;
import fr.mehdi.chessalizer.domain.model.GamePhase;
import fr.mehdi.chessalizer.domain.model.MoveEvaluation;
import fr.mehdi.chessalizer.domain.model.Opening;
import fr.mehdi.chessalizer.domain.model.PlyReview;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import fr.mehdi.chessalizer.domain.port.OpeningBook;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Analyse une partie PGN coup par coup avec un moteur d'échecs et une base d'ouvertures. */
@Service
public class GameAnalyzer {

    private final ChessEngine engine;
    private final OpeningBook book;

    public GameAnalyzer(ChessEngine engine, OpeningBook book) {
        this.engine = engine;
        this.book = book;
    }

    /** Analyses récentes, par suite de coups : rouvrir une partie déjà analysée est instantané. */
    static final int CACHE_SIZE = 20;
    private final Map<String, GameAnalysis> recent = Collections.synchronizedMap(
            new LinkedHashMap<>(CACHE_SIZE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, GameAnalysis> eldest) {
                    return size() > CACHE_SIZE;
                }
            });

    public GameAnalysis analyze(String pgn) {
        List<String> sans = PgnParser.extractSanMoves(pgn);
        if (sans.isEmpty()) throw new InvalidGameException("Aucun coup trouvé dans le PGN");
        String key = String.join(" ", sans);
        GameAnalysis cached = recent.get(key);
        if (cached != null) return cached;
        GameAnalysis analysis = compute(sans);
        recent.put(key, analysis);
        return analysis;
    }

    private GameAnalysis compute(List<String> sans) {

        List<Move> moves = toMoves(sans);

        Board board = new Board();
        List<Integer> scores = new ArrayList<>(moves.size() + 1);
        List<GamePhase> phases = new ArrayList<>(moves.size());
        List<Boolean> bookFlags = new ArrayList<>(moves.size());
        List<Integer> sacrifices = new ArrayList<>(moves.size());
        List<String> bestMoves = new ArrayList<>(moves.size() + 1);   // meilleur coup du moteur dans chaque position
        List<String> fens = new ArrayList<>(moves.size());            // position avant chaque coup
        record(board, scores, bestMoves);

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
            fens.add(board.getFen());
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
            record(board, scores, bestMoves);
        }

        List<AnalyzedMove> result = new ArrayList<>(moves.size());
        List<EvaluatedPly> plies = new ArrayList<>(moves.size());
        List<PlyReview> reviews = new ArrayList<>(moves.size());
        for (int i = 0; i < moves.size(); i++) {
            int cpBefore = scores.get(i);        // trait au joueur qui va jouer
            int cpAfter = -scores.get(i + 1);    // trait à l'adversaire : on inverse
            var evaluation = new MoveEvaluation(i + 1, sans.get(i), cpBefore, cpAfter);
            boolean brilliant = !bookFlags.get(i) && BrilliantRule.isBrilliant(sacrifices.get(i), cpBefore, cpAfter);
            result.add(AnalyzedMove.of(evaluation, phases.get(i), bookFlags.get(i), brilliant));
            plies.add(new EvaluatedPly(i + 1, sans.get(i), Moves.uci(moves.get(i)), fens.get(i), cpBefore, cpAfter,
                    bookFlags.get(i)));
            String best = bestMoves.get(i);
            reviews.add(new PlyReview(i + 1, fens.get(i), Moves.uci(moves.get(i)), best, Moves.sanOfUci(fens.get(i), best)));
        }
        return new GameAnalysis(opening, result, criticalSequences(plies, bestMoves), reviews, board.getFen(),
                theoryAtExit(fens, bookFlags));
    }

    /** Coups théoriques possibles à la place du premier coup hors théorie (leçon d'ouverture). */
    private List<TheoryMove> theoryAtExit(List<String> fens, List<Boolean> bookFlags) {
        int exit = bookFlags.indexOf(false);
        if (exit < 0) return List.of();
        Board before = new Board();
        before.loadFromFen(fens.get(exit));
        return DeviationFinder.theoryMoves(before, book);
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

    /**
     * Évalue la position (point de vue du camp au trait, centipions bornés) et note le meilleur coup
     * du moteur, obtenu par la même recherche.
     */
    private void record(Board board, List<Integer> scores, List<String> bestMoves) {
        if (board.isMated()) {
            scores.add(-EngineScore.CP_CAP);
            bestMoves.add(null);
        } else if (board.isStaleMate() || board.isDraw()) {
            scores.add(0);
            bestMoves.add(null);
        } else {
            EngineResult result = engine.analyse(board.getFen());
            scores.add(result.score().toCentipawns());
            bestMoves.add(result.bestMoveUci());
        }
    }

    /** Séquences critiques des deux camps, avec le meilleur coup du moteur à chaque demi-coup. */
    static List<CriticalSequence> criticalSequences(List<EvaluatedPly> plies, List<String> bestMoves) {
        List<CriticalSequence> sequences = new ArrayList<>();
        for (Color color : Color.values()) {
            for (CriticalSequence sequence : CriticalSequenceFinder.find(plies, color)) {
                sequences.add(withBestMoves(sequence, bestMoves));
            }
        }
        sequences.sort(java.util.Comparator.comparingInt(s -> s.first().ply()));
        return sequences;
    }

    /** Renseigne le meilleur coup de chaque demi-coup ; bestMoves.get(i) = position avant le demi-coup i + 1. */
    static CriticalSequence withBestMoves(CriticalSequence sequence, List<String> bestMoves) {
        List<CriticalSequence.Step> steps = new ArrayList<>();
        for (CriticalSequence.Step step : sequence.steps()) {
            String uci = bestMoves.get(step.ply().ply() - 1);
            steps.add(step.withBest(Moves.sanOfUci(step.ply().fenBefore(), uci), uci));
        }
        return sequence.withSteps(steps);
    }
}
