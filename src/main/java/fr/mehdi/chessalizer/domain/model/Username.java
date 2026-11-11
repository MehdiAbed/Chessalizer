package fr.mehdi.chessalizer.domain.model;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Pseudo d'un joueur Chess.com, normalisé en minuscules.
 * Le format est vérifié strictement : il sert aussi de nom de dossier pour le stockage.
 */
public record Username(String value) {

    /** Règles Chess.com : 3 à 25 caractères, lettres, chiffres, tiret et underscore. */
    private static final Pattern VALID = Pattern.compile("[a-z0-9_-]{3,25}");

    public Username {
        Objects.requireNonNull(value, "value");
        value = value.trim().toLowerCase(Locale.ROOT);
        if (!VALID.matcher(value).matches()) {
            throw new IllegalArgumentException("Pseudo invalide : 3 à 25 lettres, chiffres, '-' ou '_'");
        }
    }

    public static Username of(String value) {
        return new Username(value);
    }

    /** Vrai si le nom de joueur (en-tête PGN White/Black) correspond à ce pseudo, sans tenir compte de la casse. */
    public boolean matches(String playerName) {
        return playerName != null && playerName.trim().equalsIgnoreCase(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
