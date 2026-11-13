package fr.mehdi.chessalizer.domain.model;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Une séquence critique trouvée dans une de tes parties, prête à être rejouée comme un exercice.
 *
 * @param sequence  la séquence (ses coups, ses évaluations, les meilleurs coups du moteur)
 * @param family    famille d'ouverture de la partie
 * @param opponent  adversaire
 * @param outcome   résultat de la partie pour le joueur
 * @param timeClass cadence
 * @param date      date de la partie (null si inconnue)
 * @param link      lien Chess.com
 * @param pgn       PGN complet, pour analyser la partie
 */
public record CriticalExercise(CriticalSequence sequence, String family, String opponent, GameOutcome outcome,
                               TimeClass timeClass, LocalDate date, String link, String pgn) {

    public CriticalExercise {
        Objects.requireNonNull(sequence, "sequence");
        Objects.requireNonNull(family, "family");
        Objects.requireNonNull(opponent, "opponent");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(timeClass, "timeClass");
        Objects.requireNonNull(pgn, "pgn");
        link = link == null ? "" : link;
    }
}
