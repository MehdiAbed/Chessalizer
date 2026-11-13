package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/**
 * Résultat complet d'une recherche du moteur.
 *
 * @param score       évaluation du point de vue du camp au trait
 * @param bestMoveUci meilleur coup trouvé, en notation UCI (ex. "e2e4"), ou null s'il n'y en a pas
 *                    (position de mat ou de pat) ou si le moteur ne le fournit pas
 */
public record EngineResult(EngineScore score, String bestMoveUci) {

    public EngineResult {
        Objects.requireNonNull(score, "score");
        if (bestMoveUci != null) Uci.check(bestMoveUci);
    }
}
