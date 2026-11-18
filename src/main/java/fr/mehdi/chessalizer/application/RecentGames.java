package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.GameSource;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Les dernières parties d'un joueur, lues directement chez la source (Chess.com), <b>sans import ni
 * stockage</b> : on ne télécharge que le mois le plus récent (et les précédents si besoin). Pensé pour
 * une revue rapide de n'importe quel pseudo, y compris pour la future appli Android.
 */
@Service
public class RecentGames {

    public static final int MAX_COUNT = 10;
    /** On ne remonte pas plus loin que 3 mois pour trouver les parties. */
    static final int MAX_MONTHS = 3;

    private final GameSource source;
    private final GameLibrary library;

    public RecentGames(GameSource source, GameLibrary library) {
        this.source = source;
        this.library = library;
    }

    /**
     * @param count nombre de parties voulues (1 à {@value #MAX_COUNT})
     * @return les parties exploitables, de la plus récente à la plus ancienne (moins si le joueur en a moins)
     */
    public List<ImportedGame> latest(Username player, int count) {
        Objects.requireNonNull(player, "player");
        if (count < 1 || count > MAX_COUNT) {
            throw new IllegalArgumentException("count must be between 1 and " + MAX_COUNT + ", got " + count);
        }
        List<YearMonth> months = source.months(player);
        List<ImportedGame> result = new ArrayList<>();
        for (int m = months.size() - 1; m >= 0 && m >= months.size() - MAX_MONTHS; m--) {
            // l'ordre du fichier n'est pas fiable (Chess.com : la plus récente d'abord) : tri par date et heure
            List<PgnGame> games = GameLibrary.chronological(PgnSplitter.split(source.monthPgn(player, months.get(m))));
            for (int g = games.size() - 1; g >= 0; g--) {
                library.toImportedGame(games.get(g), player).ifPresent(result::add);
                if (result.size() == count) return result;
            }
        }
        return result;
    }
}
