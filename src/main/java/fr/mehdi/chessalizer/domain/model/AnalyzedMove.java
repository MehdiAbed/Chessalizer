package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/**
 * Un coup d'une partie analysée, avec son contexte.
 *
 * @param evaluation évaluation moteur du coup
 * @param color      camp qui a joué le coup
 * @param phase      phase de la partie après ce coup
 * @param book       vrai si le coup est théorique (il n'est alors pas jugé)
 * @param brilliant  vrai si le coup est un sacrifice brillant (voir {@link BrilliantRule})
 */
public record AnalyzedMove(MoveEvaluation evaluation, Color color, GamePhase phase, boolean book, boolean brilliant) {

    public AnalyzedMove {
        Objects.requireNonNull(evaluation, "evaluation");
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(phase, "phase");
    }

    /** Le camp est déduit du demi-coup : impair = Blancs, pair = Noirs. */
    public static AnalyzedMove of(MoveEvaluation evaluation, GamePhase phase, boolean book, boolean brilliant) {
        Objects.requireNonNull(evaluation, "evaluation");
        Color color = evaluation.ply() % 2 == 1 ? Color.WHITE : Color.BLACK;
        return new AnalyzedMove(evaluation, color, phase, book, brilliant);
    }

    public static AnalyzedMove of(MoveEvaluation evaluation, GamePhase phase, boolean book) {
        return of(evaluation, phase, book, false);
    }

    /** BOOK pour un coup théorique, BRILLIANT pour un sacrifice brillant, sinon le classement tiré de la perte. */
    public MoveClassification classification() {
        if (book) return MoveClassification.BOOK;
        if (brilliant) return MoveClassification.BRILLIANT;
        return evaluation.classification();
    }
}
