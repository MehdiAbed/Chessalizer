package fr.mehdi.chessalizer.application;

import com.github.bhlangonijr.chesslib.Board;
import fr.mehdi.chessalizer.domain.model.EngineResult;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import fr.mehdi.chessalizer.domain.port.EvaluationCache;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Évalue une position (point de vue du camp au trait, centipions bornés à ±1000) et garde le résultat
 * dans un cache : une même position n'est envoyée qu'une fois à Stockfish.
 */
@Component
public class PositionEvaluator {

    private final ChessEngine engine;
    private final EvaluationCache cache;
    private final Map<String, Optional<String>> bestMoves = new ConcurrentHashMap<>();

    public PositionEvaluator(ChessEngine engine, EvaluationCache cache) {
        this.engine = engine;
        this.cache = cache;
    }

    public int evaluate(String fen) {
        Objects.requireNonNull(fen, "fen");
        String key = key(fen);
        OptionalInt cached = cache.get(key);
        if (cached.isPresent()) return cached.getAsInt();
        return search(fen, key);
    }

    /**
     * Meilleur coup du moteur dans la position (notation UCI), ou null s'il n'y en a pas (mat, pat).
     * Les meilleurs coups sont gardés en mémoire seulement : après un redémarrage, ils sont recalculés
     * à la demande (le score, lui, vient du cache sur disque).
     */
    public String bestMove(String fen) {
        Objects.requireNonNull(fen, "fen");
        String key = key(fen);
        if (bestMoves.containsKey(key)) return bestMoves.get(key).orElse(null);
        search(fen, key);
        return bestMoves.getOrDefault(key, Optional.empty()).orElse(null);
    }

    /** Une recherche donne à la fois le score (mis en cache) et le meilleur coup (gardé en mémoire). */
    private int search(String fen, String key) {
        Board board = new Board();
        board.loadFromFen(fen);
        int score;
        String best = null;
        if (board.isMated()) score = -EngineScore.CP_CAP;
        else if (board.isStaleMate() || board.isInsufficientMaterial()) score = 0;
        else {
            EngineResult result = engine.analyse(fen);
            score = result.score().toCentipawns();
            best = result.bestMoveUci();
        }
        cache.put(key, score);
        bestMoves.put(key, Optional.ofNullable(best));
        return score;
    }

    /** Pièces, trait, roques et prise en passant : les compteurs de coups n'influencent pas l'évaluation. */
    static String key(String fen) {
        String[] fields = fen.trim().split("\\s+");
        if (fields.length < 4) throw new IllegalArgumentException("invalid FEN: " + fen);
        return String.join(" ", fields[0], fields[1], fields[2], fields[3]);
    }
}
