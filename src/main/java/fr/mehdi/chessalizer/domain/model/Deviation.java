package fr.mehdi.chessalizer.domain.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Le coup par lequel le joueur est sorti de la théorie dans une partie.
 * N'existe que si c'est le joueur, et non son adversaire, qui a quitté la base d'ouvertures.
 *
 * @param family      famille d'ouverture de la partie (ex. "Philidor Defense")
 * @param opening     dernière ouverture nommée atteinte avant la sortie (null si aucune)
 * @param color       couleur du joueur
 * @param ply         demi-coup du coup de sortie (1 = premier coup des Blancs)
 * @param line        coups théoriques joués avant, ex. "1. e4 e5 2. Nf3 d6 3. d4" (vide si sortie au 1er coup)
 * @param fenBefore   position avant le coup de sortie
 * @param san         coup joué par le joueur, en notation algébrique (ex. "Bb4")
 * @param uci         le même coup en cases de départ et d'arrivée (ex. "f8b4"), pour le dessiner
 * @param fenAfter    position après ce coup
 * @param theoryMoves coups qui seraient restés dans la théorie, en notation algébrique
 * @param theoryUci   les mêmes coups en cases de départ et d'arrivée, dans le même ordre
 * @param outcome     résultat de la partie pour le joueur
 * @param timeClass   cadence de la partie
 * @param link        lien Chess.com de la partie
 * @param date        date de la partie (null si inconnue)
 */
public record Deviation(String family, Opening opening, Color color, int ply, String line, String fenBefore,
                        String san, String uci, String fenAfter, List<String> theoryMoves, List<String> theoryUci,
                        GameOutcome outcome, TimeClass timeClass, String link, LocalDate date) {

    public Deviation {
        Objects.requireNonNull(family, "family");
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(line, "line");
        Objects.requireNonNull(fenBefore, "fenBefore");
        Objects.requireNonNull(san, "san");
        Uci.check(uci);
        Objects.requireNonNull(fenAfter, "fenAfter");
        theoryMoves = List.copyOf(Objects.requireNonNull(theoryMoves, "theoryMoves"));
        theoryUci = Uci.checkAll(theoryUci, theoryMoves.size());
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(timeClass, "timeClass");
        link = link == null ? "" : link;
        if (ply < 1) throw new IllegalArgumentException("ply must be >= 1, got " + ply);
        if ((ply % 2 == 1) != (color == Color.WHITE)) {
            throw new IllegalArgumentException("ply " + ply + " is not a " + color + " move");
        }
    }

    /** Numéro du coup tel qu'on l'écrit : "3." pour les Blancs, "3…" pour les Noirs. */
    public String moveNumber() {
        int number = (ply + 1) / 2;
        return number + (color == Color.WHITE ? "." : "…");
    }
}
