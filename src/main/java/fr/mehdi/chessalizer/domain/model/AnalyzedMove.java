package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/**
 * Un coup d'une partie analysée, avec son contexte.
 *
 * @param evaluation évaluation moteur du coup
 * @param color      camp qui a joué le coup
 * @param phase      phase de la partie après ce coup
 * @param book       vrai si le coup est théorique (il n'est alors pas jugé)
 */
public record AnalyzedMove(MoveEvaluation evaluation, Color color, GamePhase phase, boolean book) {

    public AnalyzedMove {
        Objects.requireNonNull(evaluation, "evaluation");
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(phase, "phase");
    }

    /** Le camp est déduit du demi-coup : impair = Blancs, pair = Noirs. */
    public static AnalyzedMove of(MoveEvaluation evaluation, GamePhase phase, boolean book) {
        Objects.requireNonNull(evaluation, "evaluation");
        Color color = evaluation.ply() % 2 == 1 ? Color.WHITE : Color.BLACK;
        return new AnalyzedMove(evaluation, color, phase, book);
    }

    /** BOOK pour un coup théorique, sinon le classement déduit de la perte. */
    public MoveClassification classification() {
        return book ? MoveClassification.BOOK : evaluation.classification();
    }
}
