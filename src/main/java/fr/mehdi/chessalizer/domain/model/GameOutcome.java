package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;
import java.util.Optional;

/** Résultat d'une partie du point de vue du joueur. */
public enum GameOutcome {
    WIN,
    DRAW,
    LOSS;

    /**
     * @param result résultat PGN : "1-0", "0-1" ou "1/2-1/2"
     * @param color  couleur du joueur
     * @return vide si la partie n'a pas de résultat ("*" ou inconnu)
     */
    public static Optional<GameOutcome> of(String result, Color color) {
        Objects.requireNonNull(color, "color");
        if (result == null) return Optional.empty();
        return switch (result.trim()) {
            case "1-0" -> Optional.of(color == Color.WHITE ? WIN : LOSS);
            case "0-1" -> Optional.of(color == Color.BLACK ? WIN : LOSS);
            case "1/2-1/2" -> Optional.of(DRAW);
            default -> Optional.empty();
        };
    }
}
