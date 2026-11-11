package fr.mehdi.chessalizer.application;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import fr.mehdi.chessalizer.domain.model.Opening;
import fr.mehdi.chessalizer.domain.port.OpeningBook;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * Reconnaît l'ouverture d'une partie sans moteur : rejoue les premiers coups tant que la position
 * reste dans la base, et garde la position nommée la plus profonde.
 */
@Component
public class OpeningClassifier {

    private final OpeningBook book;

    public OpeningClassifier(OpeningBook book) {
        this.book = book;
    }

    /**
     * @param opening   ouverture reconnue, ou null
     * @param bookPlies nombre de demi-coups joués dans la théorie
     */
    public record Classification(Opening opening, int bookPlies) {
        public static final Classification NONE = new Classification(null, 0);
    }

    public Classification classify(List<String> sans) {
        Objects.requireNonNull(sans, "sans");
        // Inutile de rejouer au-delà de la plus longue ligne de la base (+1 pour constater la sortie)
        int limit = (int) Math.min(sans.size(), (long) book.maxPlies() + 1);
        if (limit == 0) return Classification.NONE;

        MoveList moves = new MoveList();
        try {
            moves.loadFromSan(String.join(" ", sans.subList(0, limit)));
        } catch (RuntimeException e) {
            // Coup illisible dans les premiers coups : on classe avec ce qui a pu être lu
            moves = readablePrefix(sans.subList(0, limit));
        }

        Board board = new Board();
        Opening opening = null;
        int plies = 0;
        for (Move move : moves) {
            if (!board.legalMoves().contains(move)) break;
            board.doMove(move);
            String fen = board.getFen();
            if (!book.contains(fen)) break;
            plies++;
            opening = book.name(fen).orElse(opening);
        }
        return new Classification(opening, plies);
    }

    private static MoveList readablePrefix(List<String> sans) {
        for (int n = sans.size() - 1; n > 0; n--) {
            try {
                MoveList moves = new MoveList();
                moves.loadFromSan(String.join(" ", sans.subList(0, n)));
                return moves;
            } catch (RuntimeException ignored) {
                // essaie plus court
            }
        }
        return new MoveList();
    }
}
