package fr.mehdi.chessalizer.domain.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.PieceType;
import com.github.bhlangonijr.chesslib.Rank;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import fr.mehdi.chessalizer.domain.model.Material;

import java.util.Objects;

/** Traduit un échiquier chesslib en {@link Material} du domaine. */
public final class MaterialCounter {

    private MaterialCounter() {
    }

    public static Material of(Board board) {
        Objects.requireNonNull(board, "board");
        int whitePieces = 0, blackPieces = 0, whiteBackRank = 0, blackBackRank = 0;
        for (Square square : Square.values()) {
            if (square == Square.NONE) continue;
            Piece piece = board.getPiece(square);
            if (piece == null || piece == Piece.NONE) continue;

            boolean white = piece.getPieceSide() == Side.WHITE;
            PieceType type = piece.getPieceType();
            if (type != PieceType.KING && type != PieceType.PAWN) {
                if (white) whitePieces++;
                else blackPieces++;
            }
            if (white && square.getRank() == Rank.RANK_1) whiteBackRank++;
            if (!white && square.getRank() == Rank.RANK_8) blackBackRank++;
        }
        return new Material(whitePieces, blackPieces, whiteBackRank, blackBackRank);
    }
}
