package fr.mehdi.chessalizer.domain.model;

/**
 * Règle du coup brillant (inspirée de celle de Chess.com) : un sacrifice qui reste le meilleur coup
 * ou presque, joué dans une position qui n'était pas déjà gagnée d'avance et qui ne devient pas mauvaise.
 * Toutes les valeurs sont en centipions, du point de vue du joueur.
 */
public final class BrilliantRule {

    /** Matériel minimal sacrifié : une pièce mineure contre un pion (300 − 100). */
    public static final int MIN_SACRIFICE = 200;
    /** Perte maximale par rapport au meilleur coup. */
    public static final int MAX_LOSS = 20;
    /** Au-delà de cet avantage avant le coup (+3), la position était déjà gagnée : pas de brillant. */
    public static final int MAX_ADVANTAGE_BEFORE = 300;
    /** En dessous de cette évaluation après le coup, la position est mauvaise : pas de brillant. */
    public static final int MIN_EVAL_AFTER = -100;

    private BrilliantRule() {
    }

    /**
     * @param sacrificed matériel que l'adversaire peut gagner sur la case d'arrivée (0 si aucun)
     * @param cpBefore   évaluation avant le coup
     * @param cpAfter    évaluation après le coup
     */
    public static boolean isBrilliant(int sacrificed, int cpBefore, int cpAfter) {
        return sacrificed >= MIN_SACRIFICE
                && cpBefore - cpAfter <= MAX_LOSS
                && cpBefore <= MAX_ADVANTAGE_BEFORE
                && cpAfter >= MIN_EVAL_AFTER;
    }

    /** Premier filtre, sans moteur : seul un sacrifice suffisant peut être brillant. */
    public static boolean isCandidate(int sacrificed) {
        return sacrificed >= MIN_SACRIFICE;
    }
}
