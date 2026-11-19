package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/**
 * Un coup qui reste dans la théorie, dans les deux notations.
 *
 * @param san notation algébrique (ex. "Nf6")
 * @param uci cases de départ et d'arrivée (ex. "g8f6"), pour le dessiner
 */
public record TheoryMove(String san, String uci) {

    public TheoryMove {
        Objects.requireNonNull(san, "san");
        Uci.check(uci);
    }
}
