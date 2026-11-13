package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.service.DeviationFinder;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.Deviation;
import fr.mehdi.chessalizer.domain.model.DeviationGroup;
import fr.mehdi.chessalizer.domain.model.DeviationSummary;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.ScoreCard;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.domain.model.Username;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sorties de théorie du joueur, regroupées par ouverture : pour savoir quelles ouvertures apprendre.
 * <ul>
 *   <li>{@link #summaries} : une ligne par (famille, couleur), sans moteur, instantané ;</li>
 *   <li>{@link #detail} : les coups de sortie d'une ouverture, jugés par Stockfish (les plus fréquents).</li>
 * </ul>
 */
@Service
public class DeviationAnalyzer {

    /** Nombre maximal de coups de sortie évalués par Stockfish dans un détail (les plus fréquents). */
    public static final int MAX_EVALUATED = 20;
    /** Nombre de liens d'exemple gardés par coup de sortie. */
    static final int MAX_LINKS = 3;

    private final GameLibrary library;
    private final DeviationFinder finder;
    private final PositionEvaluator evaluator;
    private final Map<Username, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(GameLibrary.PlayerGames source, List<Deviation> deviations) {
    }

    /**
     * @param groups      coups de sortie, du plus fréquent au moins fréquent
     * @param evaluated   nombre de coups jugés par Stockfish
     * @param engineError message si Stockfish est indisponible (les coups ne sont alors pas jugés)
     */
    public record DeviationReport(List<DeviationGroup> groups, int evaluated, String engineError) {
        public DeviationReport {
            groups = List.copyOf(groups);
        }
    }

    public DeviationAnalyzer(GameLibrary library, DeviationFinder finder, PositionEvaluator evaluator) {
        this.library = library;
        this.finder = finder;
        this.evaluator = evaluator;
    }

    /** Toutes les sorties de théorie du joueur (recalculées après chaque import). */
    public List<Deviation> deviations(Username player) {
        Objects.requireNonNull(player, "player");
        GameLibrary.PlayerGames games = library.games(player);
        Cached cached = cache.get(player);
        if (cached == null || cached.source() != games) {
            List<Deviation> found = new ArrayList<>();
            for (ImportedGame game : games.games()) finder.find(game).ifPresent(found::add);
            cached = new Cached(games, List.copyOf(found));
            cache.put(player, cached);
        }
        return cached.deviations();
    }

    /** Une ligne par (famille, couleur), de l'ouverture où le joueur sort le plus souvent de la théorie à la moins. */
    public List<DeviationSummary> summaries(Username player, TimeClass timeClass) {
        record Key(String family, Color color) {}
        Map<Key, Integer> games = new LinkedHashMap<>();
        for (ImportedGame g : library.filter(player, timeClass, null, null)) {
            games.merge(new Key(g.openingFamily(), g.color()), 1, Integer::sum);
        }
        Map<Key, List<Deviation>> byOpening = new LinkedHashMap<>();
        for (Deviation d : deviations(player)) {
            if (timeClass != null && d.timeClass() != timeClass) continue;
            byOpening.computeIfAbsent(new Key(d.family(), d.color()), k -> new ArrayList<>()).add(d);
        }

        List<DeviationSummary> result = new ArrayList<>();
        byOpening.forEach((key, list) -> {
            ScoreCard score = ScoreCard.EMPTY;
            for (Deviation d : list) score = score.add(d.outcome());
            long distinct = list.stream().map(d -> groupKey(d)).distinct().count();
            double averageMove = list.stream().mapToInt(d -> (d.ply() + 1) / 2).average().orElse(0);
            int total = Math.max(games.getOrDefault(key, 0), list.size());
            result.add(new DeviationSummary(key.family(), key.color(), total, list.size(), (int) distinct,
                    score, averageMove));
        });
        result.sort(Comparator.comparing((DeviationSummary s) -> -s.deviations())
                .thenComparing(s -> s.scoreAfterExit().score())
                .thenComparing(DeviationSummary::family)
                .thenComparing(DeviationSummary::color));
        return result;
    }

    /**
     * Coups de sortie d'une ouverture, regroupés par (position, coup). Si {@code evaluate}, Stockfish juge
     * les {@value #MAX_EVALUATED} plus fréquents ; s'il est indisponible, le rapport l'indique sans échouer.
     */
    public DeviationReport detail(Username player, String family, Color color, TimeClass timeClass, boolean evaluate) {
        Objects.requireNonNull(family, "family");
        Objects.requireNonNull(color, "color");
        Map<String, List<Deviation>> grouped = new LinkedHashMap<>();
        for (Deviation d : deviations(player)) {
            if (!d.family().equals(family) || d.color() != color) continue;
            if (timeClass != null && d.timeClass() != timeClass) continue;
            grouped.computeIfAbsent(groupKey(d), k -> new ArrayList<>()).add(d);
        }

        List<DeviationGroup> groups = new ArrayList<>();
        for (List<Deviation> list : grouped.values()) groups.add(toGroup(list));
        groups.sort(Comparator.comparing((DeviationGroup g) -> -g.count())
                .thenComparing(DeviationGroup::ply)
                .thenComparing(DeviationGroup::san));

        int evaluated = 0;
        String engineError = null;
        if (evaluate) {
            for (int i = 0; i < groups.size() && i < MAX_EVALUATED; i++) {
                DeviationGroup g = groups.get(i);
                try {
                    int before = evaluator.evaluate(g.fenBefore());
                    int after = -evaluator.evaluate(g.fenAfter());
                    groups.set(i, g.withEvaluation(new DeviationGroup.Evaluation(before, after)));
                    evaluated++;
                } catch (RuntimeException e) {
                    engineError = "Stockfish indisponible : " + e.getMessage();
                    break;
                }
            }
        }
        return new DeviationReport(groups, evaluated, engineError);
    }

    private static DeviationGroup toGroup(List<Deviation> list) {
        Deviation first = list.getFirst();
        ScoreCard score = ScoreCard.EMPTY;
        for (Deviation d : list) score = score.add(d.outcome());
        List<String> links = list.stream()
                .filter(d -> !d.link().isEmpty())
                .sorted(Comparator.comparing(Deviation::date, Comparator.nullsLast(Comparator.<LocalDate>reverseOrder())))
                .map(Deviation::link)
                .distinct()
                .limit(MAX_LINKS)
                .toList();
        return new DeviationGroup(first.opening(), first.color(), first.ply(), first.line(), first.fenBefore(),
                first.san(), first.uci(), first.fenAfter(), first.theoryMoves(), first.theoryUci(), score, links, null);
    }

    /**
     * Même position et même coup. On ne garde que pièces, trait et roques : chesslib écrit une case
     * en passant après chaque poussée de deux cases, ce qui séparerait des transpositions.
     */
    private static String groupKey(Deviation d) {
        String[] f = d.fenBefore().trim().split("\\s+");
        return f[0] + " " + f[1] + " " + f[2] + "|" + d.san();
    }
}
