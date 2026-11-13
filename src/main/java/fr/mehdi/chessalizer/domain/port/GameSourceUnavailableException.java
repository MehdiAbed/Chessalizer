package fr.mehdi.chessalizer.domain.port;

/**
 * La source de parties ({@link GameSource}) est injoignable ou renvoie une réponse inattendue.
 * Les adaptateurs lèvent une sous-classe ; l'entrée web n'a besoin de connaître que celle-ci.
 */
public class GameSourceUnavailableException extends RuntimeException {
    public GameSourceUnavailableException(String message) {
        super(message);
    }

    public GameSourceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
