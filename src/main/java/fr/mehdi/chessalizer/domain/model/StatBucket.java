package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/**
 * Bilan d'un groupe de parties (ex. « le dimanche »).
 *
 * @param key       identifiant stable du groupe (ex. "SUNDAY", "22-23")
 * @param score     gains / nulles / défaites
 * @param expected  score moyen attendu d'après l'Elo (null si aucun Elo connu)
 * @param residual  écart moyen entre le résultat et l'attendu, entre −1 et +1 (null si inconnu) :
 *                  +0,05 = 5 points de score de plus que prévu par l'Elo
 * @param tStat     statistique t de cet écart (|t| ≥ 2,5 ≈ écart très peu probable par hasard), null si inconnu
 */
public record StatBucket(String key, ScoreCard score, Double expected, Double residual, Double tStat) {

    public StatBucket {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(score, "score");
    }

    public int games() {
        return score.games();
    }
}
