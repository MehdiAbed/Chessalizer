package fr.mehdi.chessalizer.infrastructure.stockfish;

/** Le moteur est introuvable, ne répond pas ou renvoie une réponse inattendue. */
public class EngineException extends RuntimeException {
    public EngineException(String message) {
        super(message);
    }

    public EngineException(String message, Throwable cause) {
        super(message, cause);
    }
}
