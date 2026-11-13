package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/**
 * Ce qu'il faut pour revoir un demi-coup sur l'échiquier.
 *
 * @param ply       numéro du demi-coup (1 = premier coup des Blancs)
 * @param fenBefore position avant le coup
 * @param uci       le coup joué, en cases de départ et d'arrivée
 * @param bestUci   meilleur coup du moteur dans la position avant le coup (null si inconnu)
 * @param bestSan   le même coup en notation algébrique (null si inconnu)
 */
public record PlyReview(int ply, String fenBefore, String uci, String bestUci, String bestSan) {

    public PlyReview {
        if (ply < 1) throw new IllegalArgumentException("ply must be >= 1, got " + ply);
        Objects.requireNonNull(fenBefore, "fenBefore");
        Uci.check(uci);
        if (bestUci != null) Uci.check(bestUci);
    }

    /** Vrai si le coup joué est celui que le moteur recommandait. */
    public boolean playedBest() {
        return uci.equals(bestUci);
    }
}
