package fr.mehdi.chessalizer.domain.service;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Extrait la suite de coups SAN de la ligne principale d'un PGN :
 * supprime les en-têtes, commentaires, variantes, NAG, numéros de coups et résultat.
 */
public final class PgnParser {

    // « ] » et « } » toujours échappés : le moteur regex d'Android (ICU) refuse une accolade fermante nue
    private static final Pattern HEADER = Pattern.compile("(?m)^\\s*\\[[^\\]]*\\]\\s*$");
    private static final Pattern BRACE_COMMENT = Pattern.compile("\\{[^\\}]*\\}");
    private static final Pattern LINE_COMMENT = Pattern.compile(";[^\\n]*");
    private static final Pattern NAG = Pattern.compile("\\$\\d+");
    private static final Pattern MOVE_NUMBER = Pattern.compile("\\d+\\.(\\.\\.)?");
    private static final Pattern RESULT = Pattern.compile("^(1-0|0-1|1/2-1/2|\\*)$");
    private static final Pattern ANNOTATION = Pattern.compile("[!?]+$");

    private PgnParser() {
    }

    public static List<String> extractSanMoves(String pgn) {
        Objects.requireNonNull(pgn, "pgn");
        String text = HEADER.matcher(pgn).replaceAll(" ");
        text = BRACE_COMMENT.matcher(text).replaceAll(" ");
        text = LINE_COMMENT.matcher(text).replaceAll(" ");
        text = removeVariations(text);
        text = NAG.matcher(text).replaceAll(" ");
        text = MOVE_NUMBER.matcher(text).replaceAll(" ");

        return Arrays.stream(text.trim().split("\\s+"))
                .filter(token -> !token.isBlank())
                .filter(token -> !RESULT.matcher(token).matches())
                .map(token -> ANNOTATION.matcher(token).replaceAll(""))
                .filter(token -> !token.isEmpty())
                .toList();
    }

    /** Supprime les variantes entre parenthèses, y compris imbriquées. */
    private static String removeVariations(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int depth = 0;
        for (char c : text.toCharArray()) {
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                if (depth == 0) throw new IllegalArgumentException("Parenthèse fermante sans ouvrante dans le PGN");
                depth--;
                out.append(' ');
            } else if (depth == 0) {
                out.append(c);
            }
        }
        if (depth != 0) throw new IllegalArgumentException("Variante non fermée dans le PGN");
        return out.toString();
    }
}
