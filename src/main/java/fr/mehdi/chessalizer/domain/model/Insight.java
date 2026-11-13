package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/**
 * Un écart statistiquement marquant : un groupe de parties où le joueur fait nettement mieux ou moins
 * bien que ce que l'Elo laissait prévoir.
 *
 * @param dimension la dimension étudiée (ex. "WEEKDAY", "SESSION", "STREAK")
 * @param bucket    le groupe et son bilan
 */
public record Insight(String dimension, StatBucket bucket) {

    public Insight {
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(bucket, "bucket");
        if (bucket.residual() == null || bucket.tStat() == null) {
            throw new IllegalArgumentException("an insight needs a residual and a t statistic");
        }
    }

    public boolean positive() {
        return bucket.residual() > 0;
    }
}
