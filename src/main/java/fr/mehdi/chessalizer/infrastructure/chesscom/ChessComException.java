package fr.mehdi.chessalizer.infrastructure.chesscom;

import fr.mehdi.chessalizer.domain.port.GameSourceUnavailableException;

/** Chess.com est injoignable ou renvoie une réponse inattendue. */
public class ChessComException extends GameSourceUnavailableException {
    public ChessComException(String message) {
        super(message);
    }

    public ChessComException(String message, Throwable cause) {
        super(message, cause);
    }
}
