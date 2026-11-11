package fr.mehdi.chessalizer.domain.model;

import java.util.List;
import java.util.Objects;

/**
 * Bilan du joueur dans une famille d'ouvertures, pour une couleur.
 *
 * @param family   famille d'ouverture (ex. "Sicilian Defense")
 * @param color    couleur jouée par le joueur
 * @param total    bilan de la famille
 * @param variants bilan de chaque variante de la famille, de la plus jouée à la moins jouée
 */
public record OpeningStats(String family, Color color, ScoreCard total, List<VariantStats> variants) {

    /** En dessous de ce nombre de parties, le bilan n'est pas jugé fiable. */
    public static final int MIN_RELIABLE_GAMES = 5;

    public OpeningStats {
        Objects.requireNonNull(family, "family");
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(total, "total");
        variants = List.copyOf(Objects.requireNonNull(variants, "variants"));
    }

    public boolean reliable() {
        return total.games() >= MIN_RELIABLE_GAMES;
    }

    /** @param name nom complet de la variante, ou {@link ImportedGame#UNKNOWN_FAMILY} */
    public record VariantStats(String eco, String name, ScoreCard score) {
        public VariantStats {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(score, "score");
        }
    }
}
