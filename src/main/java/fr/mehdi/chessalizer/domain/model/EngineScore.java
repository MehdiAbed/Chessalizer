package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/**
 * Évaluation d'une position renvoyée par un moteur, toujours du point de vue
 * du camp qui a le trait.
 *
 * @param kind  CP (centipions) ou MATE (mat en N coups ; N négatif = on se fait mater)
 * @param value nombre de centipions ou de coups avant le mat
 */
public record EngineScore(Kind kind, int value) {

    /** Plafond utilisé pour convertir un score en centipions (un mat vaut ± ce plafond). */
    public static final int CP_CAP = 1000;

    public enum Kind { CP, MATE }

    public EngineScore {
        Objects.requireNonNull(kind, "kind");
    }

    public static EngineScore cp(int centipawns) {
        return new EngineScore(Kind.CP, centipawns);
    }

    public static EngineScore mate(int moves) {
        return new EngineScore(Kind.MATE, moves);
    }

    /** Le même score vu par l'adversaire. */
    public EngineScore negate() {
        return new EngineScore(kind, -value);
    }

    /**
     * Score en centipions, borné à [-CP_CAP, CP_CAP] pour que les écarts dans
     * des positions déjà gagnées ne soient pas comptés comme des gaffes.
     * "mate 0" signifie que le camp au trait est maté.
     */
    public int toCentipawns() {
        if (kind == Kind.MATE) {
            return value > 0 ? CP_CAP : -CP_CAP;
        }
        return Math.clamp(value, -CP_CAP, CP_CAP);
    }
}
