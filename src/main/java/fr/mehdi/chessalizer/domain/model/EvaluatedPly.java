package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/**
 * Un demi-coup d'une partie, avec sa position et son évaluation.
 *
 * @param ply       numéro du demi-coup (1 = premier coup des Blancs)
 * @param san       le coup en notation algébrique
 * @param uci       le même coup en cases de départ et d'arrivée
 * @param fenBefore position avant le coup
 * @param cpBefore  évaluation avant le coup, du point de vue du camp qui joue
 * @param cpAfter   évaluation après le coup, du point de vue du camp qui joue
 * @param book      vrai si le coup est théorique
 */
public record EvaluatedPly(int ply, String san, String uci, String fenBefore, int cpBefore, int cpAfter,
                           boolean book) {

    public EvaluatedPly {
        if (ply < 1) throw new IllegalArgumentException("ply must be >= 1, got " + ply);
        Objects.requireNonNull(san, "san");
        Uci.check(uci);
        Objects.requireNonNull(fenBefore, "fenBefore");
    }

    public Color color() {
        return ply % 2 == 1 ? Color.WHITE : Color.BLACK;
    }

    /** "12." pour les Blancs, "12…" pour les Noirs. */
    public String moveNumber() {
        return (ply + 1) / 2 + (color() == Color.WHITE ? "." : "…");
    }

    /** Points de probabilité de gain perdus par ce coup. */
    public double winDrop() {
        return WinProbability.drop(cpBefore, cpAfter);
    }

    public MoveClassification classification() {
        return book ? MoveClassification.BOOK : MoveClassification.fromLoss(Math.max(0, cpBefore - cpAfter));
    }
}
