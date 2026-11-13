package fr.mehdi.chessalizer.domain.model;

/**
 * Règle d'une séquence critique (seuils en centipions, du point de vue du joueur, et en points
 * de probabilité de gain) :
 * <ol>
 *   <li>elle se termine par <b>ton coup fautif</b> : il fait perdre au moins
 *       {@value #ERROR_MIN_WIN_DROP} points de probabilité, et laisse l'adversaire à un vrai avantage
 *       (évaluation ≤ {@value #END_MAX_CP}) ;</li>
 *   <li>elle commence, au plus {@value #MAX_PLAYER_MOVES} de tes coups avant, dans une position
 *       <b>égale ou avantageuse</b> (≥ {@value #START_MIN_CP}) ;</li>
 *   <li>sur toute la séquence, tu perds au moins {@value #SEQUENCE_MIN_WIN_DROP} points de
 *       probabilité de gain : les écarts dans une partie déjà perdue (−4 → −6) ne comptent pas ;</li>
 *   <li>après une séquence, il faut revenir à une position égale ou avantageuse pour qu'une nouvelle
 *       commence : plusieurs séquences par partie sont possibles si tu reprends l'avantage.</li>
 * </ol>
 */
public final class CriticalSequenceRule {

    /** Position de départ minimale : égalité à −0,5 près, ou mieux. */
    public static final int START_MIN_CP = -50;
    /** Position d'arrivée maximale : l'adversaire a au moins +1. */
    public static final int END_MAX_CP = -100;
    /** Le coup fautif doit être au moins une imprécision franche (10 points de probabilité). */
    public static final double ERROR_MIN_WIN_DROP = 10;
    /** La séquence doit coûter au moins 25 points de probabilité de gain. */
    public static final double SEQUENCE_MIN_WIN_DROP = 25;
    /** Longueur maximale, en coups du joueur. */
    public static final int MAX_PLAYER_MOVES = 4;

    private CriticalSequenceRule() {
    }
}
