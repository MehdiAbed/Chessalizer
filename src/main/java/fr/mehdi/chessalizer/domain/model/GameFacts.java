package fr.mehdi.chessalizer.domain.model;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Les faits d'une partie utiles aux statistiques générales (sans moteur), du point de vue du joueur.
 *
 * @param start             début de la partie, en heure locale du joueur
 * @param color             couleur du joueur
 * @param outcome           résultat pour le joueur
 * @param timeClass         cadence
 * @param baseSeconds       temps de base de la pendule en secondes (null si inconnu)
 * @param playerElo         Elo du joueur au moment de la partie (null si inconnu)
 * @param opponentElo       Elo de l'adversaire (null si inconnu)
 * @param termination       façon dont la partie s'est terminée
 * @param plies             nombre de demi-coups joués
 * @param family            famille d'ouverture
 * @param bookPlies         demi-coups théoriques
 * @param clockLeftRatio    temps restant au joueur à la fin, en part du temps de base (null si inconnu)
 * @param sessionIndex      rang de la partie dans sa session de jeu (1 = première)
 * @param previousInSession résultat de la partie précédente de la même session (null si première)
 * @param lossStreakBefore  défaites consécutives juste avant, dans la même session
 */
public record GameFacts(LocalDateTime start, Color color, GameOutcome outcome, TimeClass timeClass,
                        Integer baseSeconds, Integer playerElo, Integer opponentElo, Termination termination,
                        int plies, String family, int bookPlies, Double clockLeftRatio, int sessionIndex,
                        GameOutcome previousInSession, int lossStreakBefore) {

    public GameFacts {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(timeClass, "timeClass");
        Objects.requireNonNull(termination, "termination");
        Objects.requireNonNull(family, "family");
        if (plies < 0 || bookPlies < 0) throw new IllegalArgumentException("plies must be >= 0");
        if (sessionIndex < 1) throw new IllegalArgumentException("sessionIndex must be >= 1, got " + sessionIndex);
        if (lossStreakBefore < 0) throw new IllegalArgumentException("lossStreakBefore must be >= 0");
    }

    public int hour() {
        return start.getHour();
    }

    public DayOfWeek dayOfWeek() {
        return start.getDayOfWeek();
    }

    /** 1 pour une victoire, ½ pour une nulle, 0 pour une défaite. */
    public double actualScore() {
        return switch (outcome) {
            case WIN -> 1;
            case DRAW -> 0.5;
            case LOSS -> 0;
        };
    }

    /** Score attendu d'après les deux Elo (formule Elo), ou null si un Elo manque. */
    public Double expectedScore() {
        if (playerElo == null || opponentElo == null) return null;
        return 1 / (1 + Math.pow(10, (opponentElo - playerElo) / 400.0));
    }

    /** Écart entre le résultat et ce que l'Elo laissait prévoir (−1 à +1), ou null si un Elo manque. */
    public Double residual() {
        Double expected = expectedScore();
        return expected == null ? null : actualScore() - expected;
    }

    /** Elo de l'adversaire moins celui du joueur (positif = adversaire plus fort), ou null. */
    public Integer eloGap() {
        return playerElo == null || opponentElo == null ? null : opponentElo - playerElo;
    }
}
