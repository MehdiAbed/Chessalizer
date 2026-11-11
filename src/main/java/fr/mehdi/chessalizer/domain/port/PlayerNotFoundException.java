package fr.mehdi.chessalizer.domain.port;

import fr.mehdi.chessalizer.domain.model.Username;

/** Le joueur demandé n'existe pas chez la source de parties. */
public class PlayerNotFoundException extends RuntimeException {
    public PlayerNotFoundException(Username player) {
        super("Joueur introuvable : " + player);
    }
}
