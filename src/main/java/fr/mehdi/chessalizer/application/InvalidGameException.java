package fr.mehdi.chessalizer.application;

/** Le PGN fourni est vide, mal formé ou contient un coup illégal. */
public class InvalidGameException extends RuntimeException {
    public InvalidGameException(String message) {
        super(message);
    }
}
