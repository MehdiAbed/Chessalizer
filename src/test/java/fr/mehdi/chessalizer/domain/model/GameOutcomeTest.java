package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameOutcomeTest {

    @ParameterizedTest
    @CsvSource({
            "1-0, WHITE, WIN",
            "1-0, BLACK, LOSS",
            "0-1, WHITE, LOSS",
            "0-1, BLACK, WIN",
            "1/2-1/2, WHITE, DRAW",
            "1/2-1/2, BLACK, DRAW",
            "' 1-0 ', WHITE, WIN"
    })
    void resultFromPlayerPointOfView(String result, Color color, GameOutcome expected) {
        assertEquals(Optional.of(expected), GameOutcome.of(result, color));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"*", "1-1", "0-0", "½-½", "draw", "1 - 0"})
    void unknownResultGivesEmpty(String result) {
        assertTrue(GameOutcome.of(result, Color.WHITE).isEmpty());
    }

    @Test
    void nullColorIsRejected() {
        assertThrows(NullPointerException.class, () -> GameOutcome.of("1-0", null));
    }

    @ParameterizedTest
    @EnumSource(GameOutcome.class)
    void valueOfRoundTrip(GameOutcome o) {
        assertEquals(o, GameOutcome.valueOf(o.name()));
    }
}
