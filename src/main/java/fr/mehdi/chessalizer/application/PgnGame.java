package fr.mehdi.chessalizer.application;

import java.util.Map;
import java.util.Objects;

/**
 * Une partie extraite d'un fichier PGN.
 *
 * @param headers  en-têtes, ex. White → "Hikaru" (ordre conservé)
 * @param movetext texte des coups (avec commentaires, numéros, résultat)
 * @param raw      texte PGN complet de la partie
 */
public record PgnGame(Map<String, String> headers, String movetext, String raw) {

    public PgnGame {
        headers = Map.copyOf(Objects.requireNonNull(headers, "headers"));
        Objects.requireNonNull(movetext, "movetext");
        Objects.requireNonNull(raw, "raw");
    }

    /** Valeur d'un en-tête, ou null s'il est absent. */
    public String header(String name) {
        return headers.get(name);
    }
}
