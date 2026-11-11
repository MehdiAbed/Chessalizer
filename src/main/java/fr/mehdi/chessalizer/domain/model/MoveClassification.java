package fr.mehdi.chessalizer.domain.model;

public enum MoveClassification {
    /** Coup théorique : la position reste dans la base d'ouvertures, le coup n'est pas jugé. */
    BOOK(-1),
    /** Sacrifice qui reste le meilleur coup ou presque : voir {@link BrilliantRule}. */
    BRILLIANT(-1),
    BEST(10),
    GOOD(50),
    INACCURACY(100),
    MISTAKE(250),
    BLUNDER(Integer.MAX_VALUE);

    /** Classements déduits de la perte, du plus fin au plus grave. */
    private static final MoveClassification[] BY_LOSS = {BEST, GOOD, INACCURACY, MISTAKE, BLUNDER};

    private final int maxLoss;

    MoveClassification(int maxLoss) {
        this.maxLoss = maxLoss;
    }

    public static MoveClassification fromLoss(int cpLoss) {
        for (MoveClassification c : BY_LOSS) {
            if (cpLoss <= c.maxLoss) return c;
        }
        throw new IllegalStateException("unreachable");
    }
}
