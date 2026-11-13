package fr.mehdi.chessalizer.infrastructure.stockfish;

import fr.mehdi.chessalizer.domain.port.EngineUnavailableException;

/** Le moteur est introuvable, ne répond pas ou renvoie une réponse inattendue. */
public class EngineException extends EngineUnavailableException {
    public EngineException(String message) {
        super(message);
    }

    public EngineException(String message, Throwable cause) {
        super(message, cause);
    }
}
