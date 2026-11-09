package fr.mehdi.chessalizer.domain.model;

import java.util.Objects;

/**
 * Phase de la partie, déterminée par la théorie et le matériel (inspiré du découpage de Lichess) :
 * <ol>
 *   <li>tant que la position est dans la théorie : OPENING ;</li>
 *   <li>6 pièces (dames, tours, fous, cavaliers) ou moins : ENDGAME ;</li>
 *   <li>10 pièces ou moins, ou une rangée du fond dégarnie : MIDDLEGAME ;</li>
 *   <li>sinon : OPENING.</li>
 * </ol>
 * Sur une partie, la phase ne recule jamais : voir {@link #atLeast(GamePhase)}.
 */
public enum GamePhase {
    OPENING,
    MIDDLEGAME,
    ENDGAME;

    public static final int ENDGAME_MAX_PIECES = 6;
    public static final int MIDDLEGAME_MAX_PIECES = 10;

    public static GamePhase of(boolean inBook, Material material) {
        Objects.requireNonNull(material, "material");
        if (inBook) return OPENING;
        if (material.majorsAndMinors() <= ENDGAME_MAX_PIECES) return ENDGAME;
        if (material.majorsAndMinors() <= MIDDLEGAME_MAX_PIECES || material.backRankSparse()) return MIDDLEGAME;
        return OPENING;
    }

    /** La plus avancée des deux phases (une finale ne redevient pas un milieu de jeu). */
    public GamePhase atLeast(GamePhase other) {
        Objects.requireNonNull(other, "other");
        return this.compareTo(other) >= 0 ? this : other;
    }
}
