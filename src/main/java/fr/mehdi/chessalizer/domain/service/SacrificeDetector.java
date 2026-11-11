package fr.mehdi.chessalizer.application;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.PieceType;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;

import java.util.Objects;

/**
 * Mesure, sans moteur, le matériel qu'un coup met en jeu sur sa case d'arrivée
 * (« static exchange evaluation ») : on simule la suite de prises sur cette case, chaque camp
 * prenant avec sa pièce la moins chère et pouvant s'arrêter quand ça l'arrange.
 * <p>
 * Les prises sont choisies parmi les coups légaux : clouages, rois en échec et pièces
 * « derrière » (rayons X) sont donc gérés naturellement.
 * <p>
 * Limite : seul le matériel de la case d'arrivée est mesuré. Un sacrifice qui laisse une autre
 * pièce en prise ou qui ignore une menace n'est pas vu.
 */
public final class SacrificeDetector {

    private static final int MAX_EXCHANGES = 32;

    private SacrificeDetector() {
    }

    /** Valeur d'une pièce en centipions (le roi ne peut pas être « gagné »). */
    static int value(PieceType type) {
        if (type == null) return 0;
        return switch (type) {
            case PAWN -> 100;
            case KNIGHT, BISHOP -> 300;
            case ROOK -> 500;
            case QUEEN -> 900;
            default -> 0;
        };
    }

    static int value(Piece piece) {
        return piece == null || piece == Piece.NONE ? 0 : value(piece.getPieceType());
    }

    /**
     * @param before position avant le coup (non modifiée)
     * @param move   coup légal du camp au trait
     * @return matériel perdu par le camp qui joue si l'adversaire répond au mieux sur la case
     * d'arrivée (0 si le coup ne perd rien, jamais négatif)
     */
    public static int sacrificedMaterial(Board before, Move move) {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(move, "move");
        Piece moving = before.getPiece(move.getFrom());
        if (moving == null || moving == Piece.NONE || moving.getPieceType() == PieceType.KING) return 0;

        int see = exchange(before, move);
        return Math.max(0, -see);
    }

    /**
     * Prise que l'adversaire peut faire sur la case d'arrivée juste après {@code move}, avec sa pièce
     * la moins chère, en notation UCI (ex. "e8f7") ; null si la pièce ne peut pas être prise.
     */
    public static String captureReplyUci(Board before, Move move) {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(move, "move");
        Board board = before.clone();
        board.doMove(move);
        Move capture = cheapestCapture(board, move.getTo());
        return capture == null ? null : DeviationFinder.toUci(capture);
    }

    /** Bilan matériel net de l'échange commencé par {@code move}, pour le camp qui le joue. */
    static int exchange(Board before, Move move) {
        Square target = move.getTo();
        int[] gain = new int[MAX_EXCHANGES + 2];
        gain[0] = capturedValue(before, move) + promotionBonus(move);

        Board board = before.clone();
        board.doMove(move);
        int victim = valueOnTarget(board, target);

        int depth = 0;
        while (depth < MAX_EXCHANGES) {
            Move capture = cheapestCapture(board, target);
            if (capture == null) break;
            depth++;
            gain[depth] = victim - gain[depth - 1];
            board.doMove(capture);
            victim = valueOnTarget(board, target);
        }
        // Chaque camp peut s'arrêter : on remonte en gardant le meilleur choix
        while (depth > 0) {
            gain[depth - 1] = -Math.max(-gain[depth - 1], gain[depth]);
            depth--;
        }
        return gain[0];
    }

    private static int capturedValue(Board before, Move move) {
        Piece captured = before.getPiece(move.getTo());
        if (captured != null && captured != Piece.NONE) return value(captured);
        Piece moving = before.getPiece(move.getFrom());
        // Prise en passant : le pion pris n'est pas sur la case d'arrivée
        boolean pawnDiagonal = moving.getPieceType() == PieceType.PAWN
                && move.getFrom().getFile() != move.getTo().getFile();
        return pawnDiagonal ? value(PieceType.PAWN) : 0;
    }

    private static int promotionBonus(Move move) {
        Piece promotion = move.getPromotion();
        return promotion == null || promotion == Piece.NONE ? 0 : value(promotion) - value(PieceType.PAWN);
    }

    private static int valueOnTarget(Board board, Square target) {
        return value(board.getPiece(target));
    }

    private static Move cheapestCapture(Board board, Square target) {
        Move best = null;
        int bestValue = Integer.MAX_VALUE;
        for (Move m : board.legalMoves()) {
            if (m.getTo() != target) continue;
            Piece p = board.getPiece(m.getFrom());
            int v = p.getPieceType() == PieceType.KING ? 10_000 : value(p);
            if (v < bestValue) {
                bestValue = v;
                best = m;
            }
        }
        return best;
    }
}
