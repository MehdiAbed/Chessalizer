package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScoreCardTest {

    @Test
    void emptyHasNoGamesAndZeroScore() {
        assertEquals(0, ScoreCard.EMPTY.games());
        assertEquals(0.0, ScoreCard.EMPTY.score());
    }

    @Test
    void addIsImmutable() {
        ScoreCard after = ScoreCard.EMPTY.add(GameOutcome.WIN);
        assertEquals(new ScoreCard(1, 0, 0), after);
        assertEquals(new ScoreCard(0, 0, 0), ScoreCard.EMPTY);
        assertEquals(new ScoreCard(0, 1, 0), ScoreCard.EMPTY.add(GameOutcome.DRAW));
        assertEquals(new ScoreCard(0, 0, 1), ScoreCard.EMPTY.add(GameOutcome.LOSS));
    }

    @ParameterizedTest
    @CsvSource({
            "1, 0, 0, 1.0",
            "0, 0, 1, 0.0",
            "0, 1, 0, 0.5",
            "1, 1, 1, 0.5",
            "3, 0, 1, 0.75",
            "1, 2, 1, 0.5",
            "0, 1, 3, 0.125"
    })
    void score(int w, int d, int l, double expected) {
        assertEquals(expected, new ScoreCard(w, d, l).score(), 1e-9);
        assertEquals(w + d + l, new ScoreCard(w, d, l).games());
    }

    @Test
    void negativeCountsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ScoreCard(-1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new ScoreCard(0, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> new ScoreCard(0, 0, -1));
    }

    @Test
    void nullOutcomeIsRejected() {
        assertThrows(NullPointerException.class, () -> ScoreCard.EMPTY.add(null));
    }

    @Test
    void openingStatsReliabilityBoundary() {
        var four = new OpeningStats("X", Color.WHITE, new ScoreCard(4, 0, 0), List.of());
        var five = new OpeningStats("X", Color.WHITE, new ScoreCard(4, 1, 0), List.of());
        assertFalse(four.reliable());
        assertTrue(five.reliable());
        assertEquals(5, OpeningStats.MIN_RELIABLE_GAMES);
    }

    @Test
    void openingStatsValidation() {
        assertThrows(NullPointerException.class, () -> new OpeningStats(null, Color.WHITE, ScoreCard.EMPTY, List.of()));
        assertThrows(NullPointerException.class, () -> new OpeningStats("X", null, ScoreCard.EMPTY, List.of()));
        assertThrows(NullPointerException.class, () -> new OpeningStats("X", Color.WHITE, null, List.of()));
        assertThrows(NullPointerException.class, () -> new OpeningStats("X", Color.WHITE, ScoreCard.EMPTY, null));
        assertThrows(NullPointerException.class, () -> new OpeningStats.VariantStats("A00", null, ScoreCard.EMPTY));
        assertThrows(NullPointerException.class, () -> new OpeningStats.VariantStats("A00", "x", null));
    }
}
