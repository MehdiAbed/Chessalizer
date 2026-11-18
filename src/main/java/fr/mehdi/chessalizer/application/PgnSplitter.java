package fr.mehdi.chessalizer.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Découpe un fichier PGN contenant plusieurs parties.
 * Une nouvelle partie commence à chaque ligne d'en-tête « [Tag "valeur"] » qui suit des coups.
 */
public final class PgnSplitter {

    private static final Pattern HEADER = Pattern.compile("^\\[(\\w+)\\s+\"(.*)\"\\]$");

    private PgnSplitter() {
    }

    public static List<PgnGame> split(String pgn) {
        Objects.requireNonNull(pgn, "pgn");
        List<PgnGame> games = new ArrayList<>();
        Builder current = new Builder();

        for (String line : pgn.split("\\R", -1)) {
            String trimmed = line.trim();
            Matcher header = HEADER.matcher(trimmed);
            if (header.matches()) {
                if (current.hasMoves()) {
                    games.add(current.build());
                    current = new Builder();
                }
                current.headers.put(header.group(1), header.group(2));
            } else if (!trimmed.isEmpty()) {
                current.movetext.append(trimmed).append(' ');
            }
            current.raw.append(line).append('\n');
        }
        if (current.hasMoves() || !current.headers.isEmpty()) games.add(current.build());
        return games;
    }

    private static final class Builder {
        final Map<String, String> headers = new LinkedHashMap<>();
        final StringBuilder movetext = new StringBuilder();
        final StringBuilder raw = new StringBuilder();

        boolean hasMoves() {
            return movetext.length() > 0;               // StringBuilder.isEmpty() : Java 15, absent des vieux Android
        }

        PgnGame build() {
            return new PgnGame(headers, movetext.toString().trim(), raw.toString().strip() + "\n");
        }
    }
}
