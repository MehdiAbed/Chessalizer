package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/**
 * Bilan des sorties de théorie du joueur pour une famille d'ouverture et une couleur.
 *
 * @param family          famille d'ouverture
 * @param color           couleur du joueur
 * @param games           parties jouées dans cette ouverture
 * @param deviations      parties où c'est le joueur qui est sorti de la théorie
 * @param distinctMoves   nombre de coups de sortie différents (position + coup)
 * @param scoreAfterExit  résultats des parties où le joueur est sorti de la théorie
 * @param averageExitMove numéro de coup moyen de la sortie (ex. 4,5 = vers le 4e ou 5e coup)
 */
public record DeviationSummary(String family, Color color, int games, int deviations, int distinctMoves,
                               ScoreCard scoreAfterExit, double averageExitMove) {

    public DeviationSummary {
        Objects.requireNonNull(family, "family");
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(scoreAfterExit, "scoreAfterExit");
        if (games < 0 || deviations < 0 || distinctMoves < 0) {
            throw new IllegalArgumentException("counts must be >= 0");
        }
        if (deviations > games) throw new IllegalArgumentException("deviations > games");
        if (distinctMoves > deviations) throw new IllegalArgumentException("distinctMoves > deviations");
    }

    /** Part des parties où le joueur est sorti lui-même de la théorie, entre 0 et 1. */
    public double deviationRate() {
        return games == 0 ? 0 : (double) deviations / games;
    }
}
