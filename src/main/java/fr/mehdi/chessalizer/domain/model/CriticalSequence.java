package fr.mehdi.chessalizer.domain.model;

import java.util.List;
import java.util.Objects;

/**
 * Une séquence critique : les coups (les tiens et ceux de l'adversaire entre eux) qui t'ont fait
 * passer d'une position égale ou avantageuse à une position où l'adversaire a un vrai avantage.
 * Voir {@link CriticalSequenceRule}.
 *
 * @param color couleur du joueur
 * @param steps les demi-coups de la séquence, dans l'ordre ; le premier et le dernier sont les tiens
 */
public record CriticalSequence(Color color, List<Step> steps) {

    public CriticalSequence {
        Objects.requireNonNull(color, "color");
        steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
        if (steps.isEmpty()) throw new IllegalArgumentException("steps must not be empty");
        if (steps.get(0).ply().color() != color || steps.get(steps.size() - 1).ply().color() != color) {
            throw new IllegalArgumentException("a sequence starts and ends with a " + color + " move");
        }
        for (int i = 1; i < steps.size(); i++) {
            if (steps.get(i).ply().ply() != steps.get(i - 1).ply().ply() + 1) {
                throw new IllegalArgumentException("steps must be consecutive plies");
            }
        }
    }

    /**
     * Un demi-coup de la séquence.
     *
     * @param ply     le demi-coup évalué
     * @param bestSan meilleur coup selon le moteur dans la position avant ce demi-coup (null si inconnu)
     * @param bestUci le même coup en notation UCI (null si inconnu)
     */
    public record Step(EvaluatedPly ply, String bestSan, String bestUci) {
        public Step {
            Objects.requireNonNull(ply, "ply");
            if (bestUci != null) Uci.check(bestUci);
        }

        public Step withBest(String san, String uci) {
            return new Step(ply, san, uci);
        }
    }

    public CriticalSequence withSteps(List<Step> newSteps) {
        return new CriticalSequence(color, newSteps);
    }

    /** Position de départ de l'exercice : juste avant ton premier coup de la séquence. */
    public String startFen() {
        return steps.get(0).ply().fenBefore();
    }

    public EvaluatedPly first() {
        return steps.get(0).ply();
    }

    /** Le coup qui fait basculer la partie (ton dernier coup de la séquence). */
    public EvaluatedPly error() {
        return steps.get(steps.size() - 1).ply();
    }

    /** Évaluation au début de la séquence (avant ton premier coup). */
    public int cpStart() {
        return first().cpBefore();
    }

    /** Évaluation à la fin de la séquence (après ton coup fautif). */
    public int cpEnd() {
        return error().cpAfter();
    }

    /** Points de probabilité de gain perdus sur toute la séquence. */
    public double winDrop() {
        return WinProbability.drop(cpStart(), cpEnd());
    }

    /** Nombre de tes coups dans la séquence. */
    public int playerMoves() {
        return (int) steps.stream().filter(s -> s.ply().color() == color).count();
    }
}
