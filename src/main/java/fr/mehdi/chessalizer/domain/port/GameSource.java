package fr.mehdi.chessalizer.domain.port;

import fr.mehdi.chessalizer.domain.model.Username;

import java.time.YearMonth;
import java.util.List;

/** Source extérieure de parties (ex. Chess.com), organisée par mois. */
public interface GameSource {

    /**
     * Mois pour lesquels le joueur a des parties.
     *
     * @throws PlayerNotFoundException si le joueur n'existe pas
     */
    List<YearMonth> months(Username player);

    /** Toutes les parties d'un mois, en un seul texte PGN (vide si aucune). */
    String monthPgn(Username player, YearMonth month);
}
