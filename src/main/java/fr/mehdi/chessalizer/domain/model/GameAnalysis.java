package fr.mehdi.chessalizer.domain.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Résultat de l'analyse d'une partie.
 *
 * @param opening           ouverture reconnue (la plus profonde position nommée atteinte en théorie), ou null
 * @param moves             les coups analysés, dans l'ordre
 * @param criticalSequences les séquences critiques des deux camps, dans l'ordre de la partie
 * @param reviews           pour chaque coup (même ordre que {@code moves}) : position, coup UCI, meilleur coup
 * @param finalFen          position après le dernier coup (null si inconnue)
 * @param theoryAtExit      coups qui restaient dans la théorie à la place du premier coup hors théorie
 *                          (vide si la partie ne sort pas de la théorie ou si l'information manque)
 */
public record GameAnalysis(Opening opening, List<AnalyzedMove> moves, List<CriticalSequence> criticalSequences,
                           List<PlyReview> reviews, String finalFen, List<TheoryMove> theoryAtExit) {

    public GameAnalysis {
        moves = List.copyOf(Objects.requireNonNull(moves, "moves"));
        criticalSequences = List.copyOf(Objects.requireNonNull(criticalSequences, "criticalSequences"));
        reviews = List.copyOf(Objects.requireNonNull(reviews, "reviews"));
        if (!reviews.isEmpty() && reviews.size() != moves.size()) {
            throw new IllegalArgumentException("one review per move expected");
        }
        theoryAtExit = theoryAtExit == null ? List.of() : List.copyOf(theoryAtExit);
    }

    /** Sans les coups théoriques à la sortie. */
    public GameAnalysis(Opening opening, List<AnalyzedMove> moves, List<CriticalSequence> criticalSequences,
                        List<PlyReview> reviews, String finalFen) {
        this(opening, moves, criticalSequences, reviews, finalFen, List.of());
    }

    /** Sans séquences critiques ni données de revue. */
    public GameAnalysis(Opening opening, List<AnalyzedMove> moves) {
        this(opening, moves, List.of(), List.of(), null);
    }

    public Optional<Opening> findOpening() {
        return Optional.ofNullable(opening);
    }

    /** Nombre de coups théoriques au début de la partie. */
    public int bookMoves() {
        int count = 0;                          // boucle plutôt que Stream.takeWhile, absent des vieux Android
        while (count < moves.size() && moves.get(count).book()) count++;
        return count;
    }
}
