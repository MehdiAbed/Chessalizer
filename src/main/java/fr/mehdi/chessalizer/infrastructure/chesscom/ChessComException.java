package fr.mehdi.chessalizer.infrastructure.chesscom;

/** Chess.com est injoignable ou renvoie une réponse inattendue. */
public class ChessComException extends RuntimeException {
    public ChessComException(String message) {
        super(message);
    }

    public ChessComException(String message, Throwable cause) {
        super(message, cause);
    }
}
