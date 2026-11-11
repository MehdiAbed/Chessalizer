package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MoveClassificationTest {

    @ParameterizedTest
    @CsvSource({
            "-2147483648, BEST",
            "-1, BEST",
            "0, BEST",
            "10, BEST",
            "11, GOOD",
            "50, GOOD",
            "51, INACCURACY",
            "100, INACCURACY",
            "101, MISTAKE",
            "250, MISTAKE",
            "251, BLUNDER",
            "2147483647, BLUNDER"
    })
    void fromLossBoundaries(int loss, MoveClassification expected) {
        assertEquals(expected, MoveClassification.fromLoss(loss));
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 1, 1000, Integer.MAX_VALUE})
    void bookIsNeverDerivedFromLoss(int loss) {
        assertNotEquals(MoveClassification.BOOK, MoveClassification.fromLoss(loss));
    }

    @Test
    void allConstantsExist() {
        assertEquals(7, MoveClassification.values().length);
        assertNotEquals(MoveClassification.BRILLIANT, MoveClassification.fromLoss(0));
        assertEquals(MoveClassification.BOOK, MoveClassification.valueOf("BOOK"));
        assertThrows(IllegalArgumentException.class, () -> MoveClassification.valueOf("THEORY"));
    }
}
