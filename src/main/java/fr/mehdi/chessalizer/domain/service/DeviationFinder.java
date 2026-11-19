package fr.mehdi.chessalizer.domain.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.Deviation;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.TheoryMove;
import fr.mehdi.chessalizer.domain.port.OpeningBook;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Trouve, dans une partie importée, le coup par lequel le joueur est sorti de la théorie,
 * et les coups qui seraient restés dans la théorie à sa place.
 */
public class DeviationFinder {

    private final OpeningBook book;

    public DeviationFinder(OpeningBook book) {
        this.book = book;
    }

    /** Vide si la partie reste dans la théorie jusqu'au bout, ou si c'est l'adversaire qui en sort. */
    public Optional<Deviation> find(ImportedGame game) {
        Objects.requireNonNull(game, "game");
        List<String> sans;
        try {
            sans = PgnParser.extractSanMoves(game.pgn());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }

        int ply = game.bookPlies() + 1;                       // premier demi-coup hors théorie
        if (sans.size() < ply) return Optional.empty();       // partie finie dans la théorie
        boolean whiteMove = ply % 2 == 1;
        if (whiteMove != (game.color() == Color.WHITE)) return Optional.empty(); // sortie par l'adversaire

        MoveList moves = new MoveList();
        try {
            moves.loadFromSan(String.join(" ", sans.subList(0, ply)));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        if (moves.size() != ply) return Optional.empty();

        Board board = new Board();
        for (int i = 0; i < ply - 1; i++) {
            Move move = moves.get(i);
            if (!board.legalMoves().contains(move)) return Optional.empty();
            board.doMove(move);
        }
        Move exit = moves.get(ply - 1);
        if (!board.legalMoves().contains(exit)) return Optional.empty();

        String fenBefore = board.getFen();
        List<TheoryMove> theory = theoryMoves(board);
        board.doMove(exit);

        return Optional.of(new Deviation(game.openingFamily(), game.opening(), game.color(), ply,
                formatLine(sans.subList(0, ply - 1)), fenBefore, sans.get(ply - 1), Moves.uci(exit), board.getFen(),
                theory.stream().map(TheoryMove::san).toList(), theory.stream().map(TheoryMove::uci).toList(),
                game.outcome(), game.timeClass(), game.link(), game.date()));
    }

    List<TheoryMove> theoryMoves(Board board) {
        return theoryMoves(board, book);
    }

    /** Coups légaux dont la position résultante est dans la base, triés par notation algébrique. */
    public static List<TheoryMove> theoryMoves(Board board, OpeningBook book) {
        String fen = board.getFen();
        List<TheoryMove> theory = new ArrayList<>();
        for (Move move : board.legalMoves()) {
            board.doMove(move);
            boolean inBook = book.contains(board.getFen());
            board.undoMove();
            if (inBook) theory.add(new TheoryMove(Moves.san(fen, move), Moves.uci(move)));
        }
        theory.sort(java.util.Comparator.comparing(TheoryMove::san));
        return theory;
    }

    /** "1. e4 e5 2. Nf3 d6 3. d4" ; vide si aucun coup. */
    static String formatLine(List<String> sans) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sans.size(); i++) {
            if (i % 2 == 0) sb.append(i / 2 + 1).append(". ");
            sb.append(sans.get(i)).append(' ');
        }
        return sb.toString().trim();
    }
}
