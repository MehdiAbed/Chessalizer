package fr.mehdi.chessalizer.infrastructure.stockfish;

import fr.mehdi.chessalizer.domain.model.EngineScore;

import java.util.Optional;

/** Lecture des lignes du protocole UCI renvoyées par le moteur. */
final class UciParser {

    private UciParser() {
    }

    /**
     * Extrait le score d'une ligne "info ... score cp 34 ..." ou "info ... score mate -3 ...".
     * Les scores partiels (lowerbound / upperbound) sont ignorés.
     */
    static Optional<EngineScore> parseScore(String line) {
        if (line == null || !line.startsWith("info ")) return Optional.empty();
        String[] tokens = line.trim().split("\\s+");
        for (int i = 0; i < tokens.length - 2; i++) {
            if (!tokens[i].equals("score")) continue;
            if (i + 3 < tokens.length
                    && (tokens[i + 3].equals("lowerbound") || tokens[i + 3].equals("upperbound"))) {
                return Optional.empty();
            }
            try {
                int value = Integer.parseInt(tokens[i + 2]);
                return switch (tokens[i + 1]) {
                    case "cp" -> Optional.of(EngineScore.cp(value));
                    case "mate" -> Optional.of(EngineScore.mate(value));
                    default -> Optional.empty();
                };
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    static boolean isBestMove(String line) {
        return line != null && line.startsWith("bestmove");
    }
}
