package fr.mehdi.chessalizer.domain.model;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * Une partie importée, vue par le joueur qui l'a importée.
 *
 * @param link      lien Chess.com de la partie (peut être vide)
 * @param date      date de la partie (null si inconnue)
 * @param color     couleur jouée par le joueur
 * @param opponent  pseudo de l'adversaire
 * @param outcome   résultat pour le joueur
 * @param timeClass cadence
 * @param opening   ouverture reconnue (null si aucune)
 * @param bookPlies nombre de demi-coups joués dans la théorie
 * @param pgn       PGN complet de la partie
 */
public record ImportedGame(String link, LocalDate date, Color color, String opponent, GameOutcome outcome,
                           TimeClass timeClass, Opening opening, int bookPlies, String pgn) {

    /** Nom utilisé quand aucune ouverture n'est reconnue. */
    public static final String UNKNOWN_FAMILY = "Unknown opening";

    public ImportedGame {
        link = link == null ? "" : link;
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(opponent, "opponent");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(timeClass, "timeClass");
        Objects.requireNonNull(pgn, "pgn");
        if (bookPlies < 0) throw new IllegalArgumentException("bookPlies must be >= 0, got " + bookPlies);
    }

    public Optional<Opening> findOpening() {
        return Optional.ofNullable(opening);
    }

    /** Famille de l'ouverture : la partie du nom avant « : » (ex. "Sicilian Defense"). */
    public String openingFamily() {
        return opening == null ? UNKNOWN_FAMILY : familyOf(opening.name());
    }

    public static String familyOf(String openingName) {
        Objects.requireNonNull(openingName, "openingName");
        int colon = openingName.indexOf(':');
        return (colon < 0 ? openingName : openingName.substring(0, colon)).trim();
    }
}
