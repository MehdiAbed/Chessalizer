package fr.mehdi.chessalizer.domain.model;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Validation des coups en notation UCI : case de départ + case d'arrivée (+ pièce de promotion),
 * ex. "e2e4", "e1g1" (roque), "e7e8q". Sert à dessiner les coups sur un échiquier.
 */
public final class Uci {

    private static final Pattern MOVE = Pattern.compile("[a-h][1-8][a-h][1-8][qrbnQRBN]?");

    private Uci() {
    }

    public static String check(String uci) {
        Objects.requireNonNull(uci, "uci");
        if (!MOVE.matcher(uci).matches()) throw new IllegalArgumentException("invalid UCI move: " + uci);
        return uci;
    }

    /** Copie immuable de la liste, après avoir vérifié chaque coup et la taille attendue. */
    public static List<String> checkAll(List<String> moves, int expectedSize) {
        Objects.requireNonNull(moves, "moves");
        if (moves.size() != expectedSize) {
            throw new IllegalArgumentException("expected " + expectedSize + " UCI moves, got " + moves.size());
        }
        moves.forEach(Uci::check);
        return List.copyOf(moves);
    }
}
