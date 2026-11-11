package fr.mehdi.chessalizer.domain.port;

import fr.mehdi.chessalizer.domain.model.Opening;

import java.util.Optional;

/** Base de théorie des ouvertures, interrogée par position (les transpositions sont donc reconnues). */
public interface OpeningBook {

    /** Vrai si la position (FEN) fait partie d'une ligne théorique connue. */
    boolean contains(String fen);

    /** Nom de l'ouverture si cette position exacte porte un nom dans la base. */
    Optional<Opening> name(String fen);

    /** Longueur, en demi-coups, de la plus longue ligne de la base (sert à ne pas rejouer toute une partie). */
    default int maxPlies() {
        return Integer.MAX_VALUE;
    }
}
