package fr.mehdi.chessalizer.domain.port;

/**
 * Le moteur d'échecs ({@link ChessEngine}) est introuvable, ne répond pas ou a planté.
 * Les adaptateurs lèvent une sous-classe ; l'entrée web n'a besoin de connaître que celle-ci.
 */
public class EngineUnavailableException extends RuntimeException {
    public EngineUnavailableException(String message) {
        super(message);
    }

    public EngineUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
