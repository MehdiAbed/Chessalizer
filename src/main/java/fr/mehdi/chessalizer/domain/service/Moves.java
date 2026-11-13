package fr.mehdi.chessalizer.domain.service;

import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;

import java.util.Locale;
import java.util.Objects;

/** Conversions d'un coup chesslib vers les notations utilisées par l'application. */
public final class Moves {

    private Moves() {
    }

    /** Notation UCI : "e2e4", "e1g1" pour le roque, "e7e8q" pour une promotion. */
    public static String uci(Move move) {
        Objects.requireNonNull(move, "move");
        return move.toString().toLowerCase(Locale.ROOT);
    }

    /** Notation algébrique d'un coup donné en UCI dans la position {@code fen} ; null s'il n'y est pas légal. */
    public static String sanOfUci(String fen, String uci) {
        Objects.requireNonNull(fen, "fen");
        if (uci == null) return null;
        com.github.bhlangonijr.chesslib.Board board = new com.github.bhlangonijr.chesslib.Board();
        board.loadFromFen(fen);
        for (Move move : board.legalMoves()) {
            if (uci(move).equals(uci)) return san(fen, move);
        }
        return null;
    }

    /** Notation algébrique (SAN) du coup joué dans la position {@code fen} : "Nf3", "exd5", "O-O"… */
    public static String san(String fen, Move move) {
        Objects.requireNonNull(fen, "fen");
        Objects.requireNonNull(move, "move");
        MoveList single = new MoveList(fen);
        single.add(move);
        return single.toSanArray()[0];
    }
}
