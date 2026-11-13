package fr.mehdi.chessalizer.domain.model;

/**
 * Probabilité de gain (en %) correspondant à une évaluation en centipions, formule de Lichess :
 * {@code 50 + 50 × (2 / (1 + e^(−0,00368208 × cp)) − 1)}.
 * <p>
 * Elle traduit mieux qu'une perte en centipions ce que coûte une erreur : passer de 0 à −2,5 fait
 * chuter de 50 % à 28 %, alors que passer de −4 à −6 (partie déjà perdue) ne coûte que 9 points.
 */
public final class WinProbability {

    private static final double K = 0.00368208;

    private WinProbability() {
    }

    /** Entre 0 et 100 ; 50 pour une position égale. */
    public static double of(int centipawns) {
        return 50 + 50 * (2 / (1 + Math.exp(-K * centipawns)) - 1);
    }

    /** Points de probabilité perdus en passant de {@code before} à {@code after} (jamais négatif). */
    public static double drop(int before, int after) {
        return Math.max(0, of(before) - of(after));
    }
}
