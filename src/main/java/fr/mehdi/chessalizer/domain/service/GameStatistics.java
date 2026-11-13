package fr.mehdi.chessalizer.domain.service;

import fr.mehdi.chessalizer.domain.model.GameFacts;
import fr.mehdi.chessalizer.domain.model.GameOutcome;
import fr.mehdi.chessalizer.domain.model.Insight;
import fr.mehdi.chessalizer.domain.model.StatBucket;
import fr.mehdi.chessalizer.domain.model.Termination;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Statistiques générales des parties d'un joueur, sans moteur : bilans par heure, jour, position dans
 * la session, série de défaites, écart d'Elo, longueur de partie, cadence et couleur, et détection
 * des écarts marquants par rapport à ce que l'Elo laissait prévoir.
 */
public final class GameStatistics {

    /** En dessous, un groupe est trop petit pour être jugé. */
    public static final int MIN_INSIGHT_GAMES = 30;
    /**
     * Seuil de |t| pour retenir un écart. On teste plusieurs dizaines de groupes : un seuil de 2,5
     * (au lieu du 2 habituel) limite les « découvertes » dues au hasard.
     */
    public static final double MIN_INSIGHT_T = 2.5;
    public static final int MAX_INSIGHTS = 10;

    private GameStatistics() {
    }

    /** Tous les bilans, par dimension, groupes dans un ordre d'affichage stable. */
    public record Report(StatBucket overall, Map<String, List<StatBucket>> dimensions, List<Insight> insights,
                         Map<Termination, Integer> winsBy, Map<Termination, Integer> lossesBy) {
        public Report {
            dimensions = Map.copyOf(dimensions);
            insights = List.copyOf(insights);
            winsBy = Map.copyOf(winsBy);
            lossesBy = Map.copyOf(lossesBy);
        }
    }

    public static Report compute(Collection<GameFacts> games) {
        Objects.requireNonNull(games, "games");
        BucketAccumulator overall = new BucketAccumulator("ALL");
        games.forEach(overall::add);

        Map<String, List<StatBucket>> dimensions = new LinkedHashMap<>();
        dimensions.put("HOUR", group(games, g -> String.format("%02d", g.hour()), hourKeys()));
        dimensions.put("DAYPART", group(games, GameStatistics::dayPart, List.of("NIGHT", "MORNING", "AFTERNOON", "EVENING", "LATE")));
        dimensions.put("WEEKDAY", group(games, g -> g.dayOfWeek().name(), weekdayKeys()));
        dimensions.put("WEEKEND", group(games, g -> isWeekend(g.dayOfWeek()) ? "WEEKEND" : "WEEKDAYS", List.of("WEEKDAYS", "WEEKEND")));
        dimensions.put("SESSION", group(games, GameStatistics::sessionKey, List.of("1", "2", "3", "4-5", "6+")));
        dimensions.put("STREAK", group(games, GameStatistics::streakKey, List.of("FIRST", "AFTER_WIN", "AFTER_DRAW", "AFTER_1_LOSS", "AFTER_2_LOSSES", "AFTER_3_LOSSES")));
        dimensions.put("ELO_GAP", group(games, GameStatistics::eloGapKey, List.of("MUCH_WEAKER", "WEAKER", "EQUAL", "STRONGER", "MUCH_STRONGER")));
        dimensions.put("LENGTH", group(games, GameStatistics::lengthKey, List.of("SHORT", "MEDIUM", "LONG")));
        dimensions.put("TIME_CLASS", group(games, g -> g.timeClass().name(), null));
        dimensions.put("COLOR", group(games, g -> g.color().name(), List.of("WHITE", "BLACK")));

        Map<Termination, Integer> wins = new EnumMap<>(Termination.class);
        Map<Termination, Integer> losses = new EnumMap<>(Termination.class);
        for (GameFacts g : games) {
            if (g.outcome() == GameOutcome.WIN) wins.merge(g.termination(), 1, Integer::sum);
            if (g.outcome() == GameOutcome.LOSS) losses.merge(g.termination(), 1, Integer::sum);
        }
        return new Report(overall.build(), dimensions, insights(dimensions), wins, losses);
    }

    /** Écarts marquants : groupes d'au moins 30 parties avec |t| ≥ 2,5, du plus marquant au moins marquant. */
    static List<Insight> insights(Map<String, List<StatBucket>> dimensions) {
        List<Insight> result = new ArrayList<>();
        dimensions.forEach((dimension, buckets) -> {
            if (dimension.equals("ELO_GAP")) return;       // l'écart d'Elo est déjà dans le score attendu
            if (dimension.equals("HOUR")) return;          // trop de groupes : on s'appuie sur DAYPART
            for (StatBucket b : buckets) {
                if (b.games() >= MIN_INSIGHT_GAMES && b.tStat() != null && Math.abs(b.tStat()) >= MIN_INSIGHT_T) {
                    result.add(new Insight(dimension, b));
                }
            }
        });
        result.sort(Comparator.comparingDouble((Insight i) -> -Math.abs(i.bucket().tStat())));
        return result.size() > MAX_INSIGHTS ? result.subList(0, MAX_INSIGHTS) : result;
    }

    private static List<StatBucket> group(Collection<GameFacts> games, Function<GameFacts, String> key, List<String> order) {
        Map<String, BucketAccumulator> buckets = new LinkedHashMap<>();
        if (order != null) order.forEach(k -> buckets.put(k, new BucketAccumulator(k)));
        for (GameFacts g : games) {
            String k = key.apply(g);
            if (k == null) continue;
            buckets.computeIfAbsent(k, BucketAccumulator::new).add(g);
        }
        return buckets.values().stream().map(BucketAccumulator::build).toList();
    }

    private static List<String> hourKeys() {
        List<String> keys = new ArrayList<>();
        for (int h = 0; h < 24; h++) keys.add(String.format("%02d", h));
        return keys;
    }

    private static List<String> weekdayKeys() {
        return java.util.Arrays.stream(DayOfWeek.values()).map(Enum::name).toList();
    }

    static boolean isWeekend(DayOfWeek day) {
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }

    /** Nuit 0-5 h, matin 6-11 h, après-midi 12-17 h, soirée 18-21 h, tard 22-23 h. */
    static String dayPart(GameFacts g) {
        int h = g.hour();
        if (h < 6) return "NIGHT";
        if (h < 12) return "MORNING";
        if (h < 18) return "AFTERNOON";
        if (h < 22) return "EVENING";
        return "LATE";
    }

    static String sessionKey(GameFacts g) {
        int i = g.sessionIndex();
        if (i <= 3) return String.valueOf(i);
        return i <= 5 ? "4-5" : "6+";
    }

    static String streakKey(GameFacts g) {
        if (g.previousInSession() == null) return "FIRST";
        if (g.lossStreakBefore() >= 3) return "AFTER_3_LOSSES";
        if (g.lossStreakBefore() == 2) return "AFTER_2_LOSSES";
        if (g.lossStreakBefore() == 1) return "AFTER_1_LOSS";
        return g.previousInSession() == GameOutcome.WIN ? "AFTER_WIN" : "AFTER_DRAW";
    }

    /** Adversaire beaucoup plus faible (< −150), plus faible (< −50), égal (±50), plus fort, beaucoup plus fort. */
    static String eloGapKey(GameFacts g) {
        Integer gap = g.eloGap();
        if (gap == null) return null;
        if (gap < -150) return "MUCH_WEAKER";
        if (gap < -50) return "WEAKER";
        if (gap <= 50) return "EQUAL";
        return gap <= 150 ? "STRONGER" : "MUCH_STRONGER";
    }

    /** Courte : moins de 40 demi-coups ; longue : plus de 100. */
    static String lengthKey(GameFacts g) {
        if (g.plies() < 40) return "SHORT";
        return g.plies() <= 100 ? "MEDIUM" : "LONG";
    }
}
