package fr.mehdi.chessalizer.domain.service;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.CriticalSequence;
import fr.mehdi.chessalizer.domain.model.EvaluatedPly;
import fr.mehdi.chessalizer.domain.model.WinProbability;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static fr.mehdi.chessalizer.domain.model.CriticalSequenceRule.END_MAX_CP;
import static fr.mehdi.chessalizer.domain.model.CriticalSequenceRule.ERROR_MIN_WIN_DROP;
import static fr.mehdi.chessalizer.domain.model.CriticalSequenceRule.MAX_PLAYER_MOVES;
import static fr.mehdi.chessalizer.domain.model.CriticalSequenceRule.SEQUENCE_MIN_WIN_DROP;
import static fr.mehdi.chessalizer.domain.model.CriticalSequenceRule.START_MIN_CP;

/**
 * Trouve les séquences critiques d'un joueur dans une partie évaluée
 * (voir {@link fr.mehdi.chessalizer.domain.model.CriticalSequenceRule}).
 * Calcul pur sur les évaluations : aucun moteur n'est appelé ici.
 */
public final class CriticalSequenceFinder {

    private CriticalSequenceFinder() {
    }

    /**
     * @param plies  tous les demi-coups de la partie, dans l'ordre, sans trou
     * @param player couleur du joueur dont on cherche les séquences
     * @return les séquences, dans l'ordre de la partie ; les meilleurs coups ne sont pas encore renseignés
     */
    public static List<CriticalSequence> find(List<EvaluatedPly> plies, Color player) {
        Objects.requireNonNull(plies, "plies");
        Objects.requireNonNull(player, "player");
        for (int i = 0; i < plies.size(); i++) {
            if (plies.get(i).ply() != i + 1) throw new IllegalArgumentException("plies must start at 1 without gaps");
        }

        List<Integer> mine = new ArrayList<>();          // index (dans plies) de chacun de tes coups
        for (int i = 0; i < plies.size(); i++) {
            if (plies.get(i).color() == player) mine.add(i);
        }

        List<CriticalSequence> result = new ArrayList<>();
        int lastEnd = -1;                                 // index du dernier coup fautif retenu
        for (int m = 0; m < mine.size(); m++) {
            EvaluatedPly error = plies.get(mine.get(m));
            if (error.book()) continue;
            if (error.winDrop() < ERROR_MIN_WIN_DROP || error.cpAfter() > END_MAX_CP) continue;

            // Début : ton coup le plus ancien de la fenêtre joué depuis une position égale ou meilleure
            Integer start = null;
            for (int k = Math.max(0, m - MAX_PLAYER_MOVES + 1); k <= m; k++) {
                int index = mine.get(k);
                if (index <= lastEnd) continue;            // pas de chevauchement avec la séquence précédente
                if (plies.get(index).book()) continue;     // rejouer la théorie n'apprend rien
                if (plies.get(index).cpBefore() >= START_MIN_CP) {
                    start = index;
                    break;
                }
            }
            if (start == null) continue;                   // déjà mal avant : pas de bascule ici
            if (WinProbability.drop(plies.get(start).cpBefore(), error.cpAfter()) < SEQUENCE_MIN_WIN_DROP) continue;

            List<CriticalSequence.Step> steps = new ArrayList<>();
            for (int i = start; i <= mine.get(m); i++) steps.add(new CriticalSequence.Step(plies.get(i), null, null));
            result.add(new CriticalSequence(player, steps));
            lastEnd = mine.get(m);
        }
        return result;
    }
}
