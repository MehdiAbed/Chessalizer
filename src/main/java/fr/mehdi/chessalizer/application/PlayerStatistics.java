package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.model.GameFacts;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.service.GameClusterer;
import fr.mehdi.chessalizer.domain.service.GameStatistics;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Statistiques générales d'un joueur : moments de jeu, sessions, tilt, écarts marquants et types de
 * parties (classification non supervisée). Aucun moteur : quelques secondes pour des milliers de parties.
 */
@Service
public class PlayerStatistics {

    /** Graine fixe : le même jeu de parties donne toujours les mêmes groupes. */
    static final long SEED = 42;

    private final GameLibrary library;
    private final ZoneId zone;
    private final Map<Username, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(GameLibrary.PlayerGames source, List<GameFacts> facts) {
    }

    /**
     * @param games      nombre de parties prises en compte
     * @param timezone   fuseau utilisé pour les heures
     * @param report     bilans par dimension et écarts marquants
     * @param clustering types de parties
     */
    public record StatsReport(int games, String timezone, GameStatistics.Report report,
                              GameClusterer.Clustering clustering) {
    }

    public PlayerStatistics(GameLibrary library, @Value("${chessalizer.timezone:}") String timezone) {
        this.library = library;
        this.zone = timezone == null || timezone.isBlank() ? ZoneId.systemDefault() : ZoneId.of(timezone);
    }

    /** Faits de toutes les parties du joueur, dans l'ordre chronologique (recalculés après un import). */
    public List<GameFacts> facts(Username player) {
        Objects.requireNonNull(player, "player");
        GameLibrary.PlayerGames games = library.games(player);
        Cached cached = cache.get(player);
        if (cached == null || cached.source() != games) {
            cached = new Cached(games, List.copyOf(GameFactsExtractor.extract(games.games(), zone)));
            cache.put(player, cached);
        }
        return cached.facts();
    }

    /** Les sessions sont calculées sur toutes les parties, puis on filtre par cadence. */
    public StatsReport report(Username player, TimeClass timeClass) {
        List<GameFacts> facts = facts(player).stream()
                .filter(f -> timeClass == null || f.timeClass() == timeClass)
                .toList();
        return new StatsReport(facts.size(), zone.getId(), GameStatistics.compute(facts),
                GameClusterer.cluster(facts, SEED));
    }
}
