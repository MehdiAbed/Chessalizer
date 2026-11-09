package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Ouverture nommée.
 *
 * @param eco  code ECO, de A00 à E99
 * @param name nom de l'ouverture, ex. "French Defense: Winawer Variation"
 */
public record Opening(String eco, String name) {

    private static final Pattern ECO = Pattern.compile("[A-E]\\d\\d");

    public Opening {
        Objects.requireNonNull(eco, "eco");
        Objects.requireNonNull(name, "name");
        if (!ECO.matcher(eco).matches()) throw new IllegalArgumentException("invalid ECO code: " + eco);
        if (name.isBlank()) throw new IllegalArgumentException("name must not be blank");
    }
}
