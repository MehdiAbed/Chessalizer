package fr.mehdi.chessalizer.domain.service;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.OpeningStats;
import fr.mehdi.chessalizer.domain.model.OpeningStats.VariantStats;
import fr.mehdi.chessalizer.domain.model.ScoreCard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Regroupe les parties par (couleur, famille d'ouverture) et calcule le bilan de chaque groupe.
 * Tri : d'abord les ouvertures fiables (assez de parties), de la pire à la meilleure ;
 * puis les ouvertures peu jouées, de la plus jouée à la moins jouée.
 */
public final class OpeningStatsCalculator {

    private OpeningStatsCalculator() {
    }

    static final Comparator<OpeningStats> WORST_FIRST = Comparator
            .comparing((OpeningStats s) -> !s.reliable())
            .thenComparing(s -> s.reliable() ? s.total().score() : 0)
            .thenComparing(s -> -s.total().games())
            .thenComparing(OpeningStats::family)
            .thenComparing(OpeningStats::color);

    public static List<OpeningStats> compute(Collection<ImportedGame> games) {
        Objects.requireNonNull(games, "games");
        record Key(Color color, String family) {}
        record VariantKey(String eco, String name) {}

        Map<Key, ScoreCard> totals = new LinkedHashMap<>();
        Map<Key, Map<VariantKey, ScoreCard>> variants = new LinkedHashMap<>();
        for (ImportedGame game : games) {
            Key key = new Key(game.color(), game.openingFamily());
            VariantKey variant = game.findOpening()
                    .map(o -> new VariantKey(o.eco(), o.name()))
                    .orElse(new VariantKey(null, ImportedGame.UNKNOWN_FAMILY));
            totals.merge(key, ScoreCard.EMPTY.add(game.outcome()), OpeningStatsCalculator::sum);
            variants.computeIfAbsent(key, k -> new LinkedHashMap<>())
                    .merge(variant, ScoreCard.EMPTY.add(game.outcome()), OpeningStatsCalculator::sum);
        }

        List<OpeningStats> result = new ArrayList<>();
        totals.forEach((key, total) -> {
            List<VariantStats> variantStats = variants.get(key).entrySet().stream()
                    .map(e -> new VariantStats(e.getKey().eco(), e.getKey().name(), e.getValue()))
                    .sorted(Comparator.comparing((VariantStats v) -> -v.score().games()).thenComparing(VariantStats::name))
                    .toList();
            result.add(new OpeningStats(key.family(), key.color(), total, variantStats));
        });
        result.sort(WORST_FIRST);
        return result;
    }

    private static ScoreCard sum(ScoreCard a, ScoreCard b) {
        return new ScoreCard(a.wins() + b.wins(), a.draws() + b.draws(), a.losses() + b.losses());
    }
}
