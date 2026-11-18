package fr.mehdi.chessalizer.domain.port;

import fr.mehdi.chessalizer.domain.model.Username;

import java.time.YearMonth;
import java.util.OptionalInt;
import java.util.SortedSet;

/** Stockage local des parties importées, par joueur et par mois. */
public interface GameStore {

    /** Mois déjà stockés pour ce joueur, du plus ancien au plus récent. */
    SortedSet<YearMonth> months(Username player);

    /** Enregistre (ou remplace) le PGN d'un mois. */
    void save(Username player, YearMonth month, String pgn);

    /** PGN d'un mois stocké (vide si absent). */
    String read(Username player, YearMonth month);

    /** Nombre de dernières parties choisi au dernier import ; vide = tout l'historique. */
    OptionalInt importLimit(Username player);

    /** Enregistre ce choix ({@code null} = tout l'historique). */
    void saveImportLimit(Username player, Integer limit);
}
