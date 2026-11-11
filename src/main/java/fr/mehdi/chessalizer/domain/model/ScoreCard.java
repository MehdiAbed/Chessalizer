package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/** Bilan gains / nulles / défaites sur un ensemble de parties. */
public record ScoreCard(int wins, int draws, int losses) {

    public static final ScoreCard EMPTY = new ScoreCard(0, 0, 0);

    public ScoreCard {
        if (wins < 0 || draws < 0 || losses < 0) {
            throw new IllegalArgumentException("counts must be >= 0: " + wins + "/" + draws + "/" + losses);
        }
    }

    public ScoreCard add(GameOutcome outcome) {
        Objects.requireNonNull(outcome, "outcome");
        return switch (outcome) {
            case WIN -> new ScoreCard(wins + 1, draws, losses);
            case DRAW -> new ScoreCard(wins, draws + 1, losses);
            case LOSS -> new ScoreCard(wins, draws, losses + 1);
        };
    }

    public int games() {
        return wins + draws + losses;
    }

    /** Score entre 0 et 1 : (gains + ½ nulles) / parties. 0 si aucune partie. */
    public double score() {
        int games = games();
        return games == 0 ? 0 : (wins + draws / 2.0) / games;
    }
}
