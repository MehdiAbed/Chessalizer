package fr.mehdi.chessalizer.domain.model;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Un coup brillant trouvé dans une partie importée.
 *
 * @param family     famille d'ouverture de la partie
 * @param color      couleur du joueur
 * @param ply        demi-coup du coup brillant
 * @param san        le coup
 * @param uci        le même coup en cases de départ et d'arrivée (ex. "c4f7"), pour le dessiner
 * @param captureUci la prise que l'adversaire peut faire sur la pièce sacrifiée (ex. "e8f7"), ou null
 * @param fenBefore  position avant le coup
 * @param sacrificed matériel sacrifié, en centipions
 * @param cpBefore   évaluation avant le coup (point de vue du joueur)
 * @param cpAfter    évaluation après le coup (point de vue du joueur)
 * @param outcome    résultat de la partie pour le joueur
 * @param timeClass  cadence
 * @param opponent   adversaire
 * @param date       date de la partie (null si inconnue)
 * @param link       lien Chess.com
 * @param pgn        PGN complet, pour relancer l'analyse de la partie
 */
public record BrilliantMove(String family, Color color, int ply, String san, String uci, String captureUci,
                            String fenBefore, int sacrificed, int cpBefore, int cpAfter, GameOutcome outcome,
                            TimeClass timeClass, String opponent, LocalDate date, String link, String pgn) {

    public BrilliantMove {
        Objects.requireNonNull(family, "family");
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(san, "san");
        Uci.check(uci);
        if (captureUci != null) Uci.check(captureUci);
        Objects.requireNonNull(fenBefore, "fenBefore");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(timeClass, "timeClass");
        Objects.requireNonNull(opponent, "opponent");
        Objects.requireNonNull(pgn, "pgn");
        link = link == null ? "" : link;
        if (ply < 1) throw new IllegalArgumentException("ply must be >= 1, got " + ply);
        if ((ply % 2 == 1) != (color == Color.WHITE)) {
            throw new IllegalArgumentException("ply " + ply + " is not a " + color + " move");
        }
        if (sacrificed < 0) throw new IllegalArgumentException("sacrificed must be >= 0, got " + sacrificed);
    }

    /** Numéro du coup tel qu'on l'écrit : "12." pour les Blancs, "12…" pour les Noirs. */
    public String moveNumber() {
        int number = (ply + 1) / 2;
        return number + (color == Color.WHITE ? "." : "…");
    }
}
