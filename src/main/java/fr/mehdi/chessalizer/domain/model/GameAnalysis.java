package fr.mehdi.chessalizer.domain.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Résultat de l'analyse d'une partie.
 *
 * @param opening ouverture reconnue (la plus profonde position nommée atteinte en théorie), ou null
 * @param moves   les coups analysés, dans l'ordre
 */
public record GameAnalysis(Opening opening, List<AnalyzedMove> moves) {

    public GameAnalysis {
        moves = List.copyOf(Objects.requireNonNull(moves, "moves"));
    }

    public Optional<Opening> findOpening() {
        return Optional.ofNullable(opening);
    }

    /** Nombre de coups théoriques au début de la partie. */
    public int bookMoves() {
        return (int) moves.stream().takeWhile(AnalyzedMove::book).count();
    }
}
