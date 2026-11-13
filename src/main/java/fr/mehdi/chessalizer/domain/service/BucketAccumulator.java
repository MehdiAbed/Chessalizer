package fr.mehdi.chessalizer.domain.service;

import fr.mehdi.chessalizer.domain.model.GameFacts;
import fr.mehdi.chessalizer.domain.model.ScoreCard;
import fr.mehdi.chessalizer.domain.model.StatBucket;

/** Additionne des parties pour en faire un {@link StatBucket} (moyenne et écart-type du résidu). */
final class BucketAccumulator {

    private final String key;
    private ScoreCard score = ScoreCard.EMPTY;
    private int withElo;
    private double sumExpected;
    private double sumResidual;
    private double sumResidualSquares;

    BucketAccumulator(String key) {
        this.key = key;
    }

    void add(GameFacts game) {
        score = score.add(game.outcome());
        Double residual = game.residual();
        if (residual != null) {
            withElo++;
            sumExpected += game.expectedScore();
            sumResidual += residual;
            sumResidualSquares += residual * residual;
        }
    }

    StatBucket build() {
        if (withElo == 0) return new StatBucket(key, score, null, null, null);
        double mean = sumResidual / withElo;
        Double t = null;
        if (withElo >= 2) {
            double variance = (sumResidualSquares - withElo * mean * mean) / (withElo - 1);
            double stdError = Math.sqrt(Math.max(variance, 0) / withElo);
            t = stdError == 0 ? 0.0 : mean / stdError;
        }
        return new StatBucket(key, score, sumExpected / withElo, mean, t);
    }
}
