package fr.mehdi.chessalizer.domain.port;

import fr.mehdi.chessalizer.domain.model.EngineScore;

/** Moteur d'échecs capable d'évaluer une position. */
public interface ChessEngine {

    /**
     * @param fen position au format FEN
     * @return l'évaluation du point de vue du camp au trait
     */
    EngineScore evaluate(String fen);
}
