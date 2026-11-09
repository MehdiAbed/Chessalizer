package fr.mehdi.chessalizer.domain.model;

/**
 * Matériel présent sur l'échiquier, utilisé pour déterminer la phase de jeu.
 *
 * @param whitePieces    dames + tours + fous + cavaliers blancs (ni roi ni pions)
 * @param blackPieces    dames + tours + fous + cavaliers noirs (ni roi ni pions)
 * @param whiteBackRank  nombre de pièces blanches (tous types) sur la 1re rangée
 * @param blackBackRank  nombre de pièces noires (tous types) sur la 8e rangée
 */
public record Material(int whitePieces, int blackPieces, int whiteBackRank, int blackBackRank) {

    /** Au maximum 7 pièces d'origine + 8 promotions. */
    public static final int MAX_PIECES_PER_SIDE = 15;
    public static final int BACK_RANK_SQUARES = 8;
    /** En dessous de ce nombre de pièces sur sa rangée du fond, un camp est considéré comme développé. */
    public static final int SPARSE_BACK_RANK_THRESHOLD = 4;

    /** Position initiale : 7 pièces et 8 occupants de la rangée du fond de chaque côté. */
    public static final Material START = new Material(7, 7, 8, 8);

    public Material {
        check("whitePieces", whitePieces, MAX_PIECES_PER_SIDE);
        check("blackPieces", blackPieces, MAX_PIECES_PER_SIDE);
        check("whiteBackRank", whiteBackRank, BACK_RANK_SQUARES);
        check("blackBackRank", blackBackRank, BACK_RANK_SQUARES);
    }

    private static void check(String name, int value, int max) {
        if (value < 0 || value > max) {
            throw new IllegalArgumentException(name + " must be in [0, " + max + "], got " + value);
        }
    }

    /** Nombre total de dames, tours, fous et cavaliers des deux camps. */
    public int majorsAndMinors() {
        return whitePieces + blackPieces;
    }

    /** Vrai si au moins un camp a dégarni sa rangée du fond (pièces développées). */
    public boolean backRankSparse() {
        return whiteBackRank < SPARSE_BACK_RANK_THRESHOLD || blackBackRank < SPARSE_BACK_RANK_THRESHOLD;
    }
}
