package fr.mehdi.chessalizer.domain.model;

import java.util.List;
import java.util.Objects;

/**
 * Un même coup de sortie de théorie, joué dans la même position, regroupé sur plusieurs parties.
 *
 * @param opening     dernière ouverture nommée avant la sortie (null si aucune)
 * @param color       couleur du joueur
 * @param ply         demi-coup du coup de sortie
 * @param line        coups théoriques joués avant
 * @param fenBefore   position avant le coup
 * @param san         coup joué
 * @param uci         le même coup en cases de départ et d'arrivée (ex. "f8b4")
 * @param fenAfter    position après le coup
 * @param theoryMoves coups qui seraient restés dans la théorie
 * @param theoryUci   les mêmes coups en cases de départ et d'arrivée, dans le même ordre
 * @param score       résultats des parties où ce coup a été joué
 * @param links       liens de quelques parties d'exemple (les plus récentes)
 * @param evaluation  jugement de Stockfish sur le coup (null si non évalué)
 */
public record DeviationGroup(Opening opening, Color color, int ply, String line, String fenBefore, String san,
                             String uci, String fenAfter, List<String> theoryMoves, List<String> theoryUci,
                             ScoreCard score, List<String> links, Evaluation evaluation) {

    public DeviationGroup {
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(line, "line");
        Objects.requireNonNull(fenBefore, "fenBefore");
        Objects.requireNonNull(san, "san");
        Uci.check(uci);
        Objects.requireNonNull(fenAfter, "fenAfter");
        theoryMoves = List.copyOf(Objects.requireNonNull(theoryMoves, "theoryMoves"));
        theoryUci = Uci.checkAll(theoryUci, theoryMoves.size());
        Objects.requireNonNull(score, "score");
        links = List.copyOf(Objects.requireNonNull(links, "links"));
    }

    public DeviationGroup withEvaluation(Evaluation evaluation) {
        return new DeviationGroup(opening, color, ply, line, fenBefore, san, uci, fenAfter, theoryMoves, theoryUci,
                score, links, evaluation);
    }

    /** Nombre de parties où ce coup a été joué. */
    public int count() {
        return score.games();
    }

    /** Numéro du coup tel qu'on l'écrit : "3." pour les Blancs, "3…" pour les Noirs. */
    public String moveNumber() {
        int number = (ply + 1) / 2;
        return number + (color == Color.WHITE ? "." : "…");
    }

    /**
     * Évaluation Stockfish du coup, du point de vue du joueur, en centipions bornés à ±1000.
     *
     * @param cpBefore position avant le coup
     * @param cpAfter  position après le coup
     */
    public record Evaluation(int cpBefore, int cpAfter) {

        public int cpLoss() {
            return Math.max(0, cpBefore - cpAfter);
        }

        public MoveClassification classification() {
            return MoveClassification.fromLoss(cpLoss());
        }
    }
}
