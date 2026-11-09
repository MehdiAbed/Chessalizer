package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

public record MoveEvaluation(int ply, String san, int cpBefore, int cpAfter) {
    public MoveEvaluation {                         // constructeur compact
        if (ply < 1) throw new IllegalArgumentException("ply must be >= 1, got " + ply);
        Objects.requireNonNull(san, "san");
    }

    public int cpLoss() {
        return Math.max(0, cpBefore - cpAfter);
    }

    public MoveClassification classification() {
        return MoveClassification.fromLoss(cpLoss());
    }
}
