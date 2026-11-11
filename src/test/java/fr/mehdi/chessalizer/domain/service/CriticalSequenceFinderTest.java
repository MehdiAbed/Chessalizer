package fr.mehdi.chessalizer.domain.service;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.CriticalSequence;
import fr.mehdi.chessalizer.domain.model.EvaluatedPly;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CriticalSequenceFinderTest {

    /**
     * Construit une partie à partir de l'évaluation, vue des Blancs, de chaque position
     * (index 0 = position de départ). evals.length - 1 demi-coups.
     */
    static List<EvaluatedPly> game(int bookPlies, int... whiteEvals) {
        List<EvaluatedPly> plies = new ArrayList<>();
        for (int i = 0; i < whiteEvals.length - 1; i++) {
            int ply = i + 1;
            boolean white = ply % 2 == 1;
            int before = white ? whiteEvals[i] : -whiteEvals[i];
            int after = white ? whiteEvals[i + 1] : -whiteEvals[i + 1];
            plies.add(new EvaluatedPly(ply, "m" + ply, "e2e4", "fen" + ply, before, after, ply <= bookPlies));
        }
        return plies;
    }

    static List<Integer> plies(CriticalSequence s) {
        return s.steps().stream().map(st -> st.ply().ply()).toList();
    }

    @Test
    void blunderFromEqualAfterSteadyPlay() {
        // Blancs : 20, 20, 30, 20 puis 9. ? : 20 -> -300
        List<EvaluatedPly> g = game(0, 20, 20, 30, 30, 20, 20, 20, 20, 20, -300, -300);
        List<CriticalSequence> found = CriticalSequenceFinder.find(g, Color.WHITE);
        assertEquals(1, found.size());
        CriticalSequence s = found.getFirst();
        // fenêtre de 4 coups blancs maximum : plies 3, 5, 7, 9 (et les coups noirs entre eux)
        assertEquals(List.of(3, 4, 5, 6, 7, 8, 9), plies(s));
        assertEquals(9, s.error().ply());
        assertEquals(30, s.cpStart());
        assertEquals(-300, s.cpEnd());
        assertEquals(4, s.playerMoves());
        assertEquals("fen3", s.startFen());
        assertTrue(s.winDrop() >= 25);
    }

    @Test
    void slideOverSeveralMovesEndsAtTheDecisiveError() {
        // coups blancs : +30 -> -20, puis -20 -> -80, puis -80 -> -280 : glissade puis erreur
        List<EvaluatedPly> g = game(0, 30, -20, -20, -80, -80, -280, -280);
        CriticalSequence s = CriticalSequenceFinder.find(g, Color.WHITE).getFirst();
        assertEquals(1, s.first().ply());
        assertEquals(5, s.error().ply());
    }

    @Test
    void startSkipsPositionsAlreadyWorse() {
        // ply 1 depuis -80 (déjà moins bien), ply 3 depuis -30 (égal) -> la séquence commence au ply 3
        List<EvaluatedPly> g = game(0, -80, -80, -30, -30, -30, -400, -400);
        CriticalSequence s = CriticalSequenceFinder.find(g, Color.WHITE).getFirst();
        assertEquals(3, s.first().ply());
        assertEquals(5, s.error().ply());
    }

    @Test
    void alreadyLostPositionsDoNotCount() {
        // -400 -> -600 : 200 cp perdus, mais la partie était déjà perdue
        assertTrue(CriticalSequenceFinder.find(game(0, -400, -600, -600), Color.WHITE).isEmpty());
    }

    @Test
    void slowDeclineWithoutRealErrorIsNotCritical() {
        // chaque coup ne perd que ~5 points de probabilité
        assertTrue(CriticalSequenceFinder.find(game(0, 0, -60, -60, -120, -120, -180, -180), Color.WHITE).isEmpty());
    }

    @Test
    void endMustGiveTheOpponentARealAdvantage() {
        // +300 -> 0 : grosse perte de probabilité, mais la position reste égale
        assertTrue(CriticalSequenceFinder.find(game(0, 300, 0, 0), Color.WHITE).isEmpty());
        // -99 n'est pas encore un vrai avantage adverse, -100 oui
        assertTrue(CriticalSequenceFinder.find(game(0, 200, -99, -99), Color.WHITE).isEmpty());
        assertEquals(1, CriticalSequenceFinder.find(game(0, 200, -100, -100), Color.WHITE).size());
    }

    @Test
    void startBoundaryIsMinusFifty() {
        assertEquals(1, CriticalSequenceFinder.find(game(0, -50, -400, -400), Color.WHITE).size());
        assertTrue(CriticalSequenceFinder.find(game(0, -51, -400, -400), Color.WHITE).isEmpty());
    }

    @Test
    void severalSequencesWhenTheAdvantageIsRegained() {
        // erreur au ply 1, l'adversaire se trompe (ply 2), nouvelle séquence du ply 3 au ply 5
        List<EvaluatedPly> g = game(0, 20, -300, 50, 50, 50, -400, -400);
        List<CriticalSequence> found = CriticalSequenceFinder.find(g, Color.WHITE);
        assertEquals(2, found.size());
        assertEquals(1, found.get(0).error().ply());
        assertEquals(3, found.get(1).first().ply(), "pas de chevauchement avec la première");
        assertEquals(5, found.get(1).error().ply());
    }

    @Test
    void noNewSequenceWithoutRecovery() {
        // après l'erreur, la position reste mauvaise : la 2e chute (-300 -> -700) ne compte pas
        List<EvaluatedPly> g = game(0, 20, -300, -300, -700, -700);
        assertEquals(1, CriticalSequenceFinder.find(g, Color.WHITE).size());
    }

    @Test
    void bookMovesAreNeitherErrorsNorStarts() {
        // erreur sur un coup théorique : ignorée
        assertTrue(CriticalSequenceFinder.find(game(3, 20, -300, -300), Color.WHITE).isEmpty());
        // coups 1 et 3 théoriques : la séquence commence au ply 5
        CriticalSequence s = CriticalSequenceFinder.find(game(4, 20, 20, 20, 20, 20, -300, -300), Color.WHITE).getFirst();
        assertEquals(5, s.first().ply());
    }

    @Test
    void eachSideHasItsOwnSequences() {
        // les Noirs gaffent au ply 4 (+20 -> +350 vu des Blancs)
        List<EvaluatedPly> g = game(0, 20, 20, 20, 20, 350);
        assertTrue(CriticalSequenceFinder.find(g, Color.WHITE).isEmpty());
        CriticalSequence black = CriticalSequenceFinder.find(g, Color.BLACK).getFirst();
        assertEquals(Color.BLACK, black.color());
        assertEquals(4, black.error().ply());
        assertEquals(-350, black.cpEnd());
    }

    @Test
    void mateCountsAsCapped() {
        List<EvaluatedPly> g = game(0, 0, -1000);
        assertEquals(-1000, CriticalSequenceFinder.find(g, Color.WHITE).getFirst().cpEnd());
    }

    @Test
    void emptyOrShortGames() {
        assertTrue(CriticalSequenceFinder.find(List.of(), Color.WHITE).isEmpty());
        assertTrue(CriticalSequenceFinder.find(game(0, 0, -500), Color.BLACK).isEmpty());
        assertEquals(1, CriticalSequenceFinder.find(game(0, 0, -500), Color.WHITE).size());
    }

    @Test
    void invalidInput() {
        List<EvaluatedPly> gap = new ArrayList<>(game(0, 0, 0, 0, 0));
        gap.remove(1);
        assertThrows(IllegalArgumentException.class, () -> CriticalSequenceFinder.find(gap, Color.WHITE));
        assertThrows(NullPointerException.class, () -> CriticalSequenceFinder.find(null, Color.WHITE));
        assertThrows(NullPointerException.class, () -> CriticalSequenceFinder.find(List.of(), null));
    }
}
