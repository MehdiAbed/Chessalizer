package fr.mehdi.chessalizer.domain.port;

import fr.mehdi.chessalizer.domain.model.EngineResult;
import fr.mehdi.chessalizer.domain.model.EngineScore;

/** Moteur d'échecs capable d'évaluer une position. */
public interface ChessEngine {

    /**
     * @param fen position au format FEN
     * @return l'évaluation du point de vue du camp au trait
     */
    EngineScore evaluate(String fen);

    /**
     * Évaluation et meilleur coup en une seule recherche. Par défaut, sans meilleur coup :
     * un moteur qui le connaît (Stockfish) redéfinit cette méthode.
     */
    default EngineResult analyse(String fen) {
        return new EngineResult(evaluate(fen), null);
    }
}
