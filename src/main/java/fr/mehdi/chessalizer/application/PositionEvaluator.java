package fr.mehdi.chessalizer.application;

import com.github.bhlangonijr.chesslib.Board;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import fr.mehdi.chessalizer.domain.port.EvaluationCache;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.OptionalInt;

/**
 * Évalue une position (point de vue du camp au trait, centipions bornés à ±1000) et garde le résultat
 * dans un cache : une même position n'est envoyée qu'une fois à Stockfish.
 */
@Component
public class PositionEvaluator {

    private final ChessEngine engine;
    private final EvaluationCache cache;

    @Autowired
    public PositionEvaluator(ChessEngine engine, EvaluationCache cache) {
        this.engine = engine;
        this.cache = cache;
    }

    /** Avec un cache en mémoire seulement. */
    public PositionEvaluator(ChessEngine engine) {
        this(engine, EvaluationCache.inMemory());
    }

    public int evaluate(String fen) {
        Objects.requireNonNull(fen, "fen");
        String key = key(fen);
        OptionalInt cached = cache.get(key);
        if (cached.isPresent()) return cached.getAsInt();

        Board board = new Board();
        board.loadFromFen(fen);
        int score;
        if (board.isMated()) score = -EngineScore.CP_CAP;
        else if (board.isStaleMate() || board.isInsufficientMaterial()) score = 0;
        else score = engine.evaluate(fen).toCentipawns();
        cache.put(key, score);
        return score;
    }

    /** Pièces, trait, roques et prise en passant : les compteurs de coups n'influencent pas l'évaluation. */
    static String key(String fen) {
        String[] fields = fen.trim().split("\\s+");
        if (fields.length < 4) throw new IllegalArgumentException("invalid FEN: " + fen);
        return String.join(" ", fields[0], fields[1], fields[2], fields[3]);
    }
}
