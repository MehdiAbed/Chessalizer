package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaterialTest {

    @Test
    void startPosition() {
        assertEquals(14, Material.START.majorsAndMinors());
        assertFalse(Material.START.backRankSparse());
    }

    @ParameterizedTest
    @CsvSource({"0, 0, 0", "1, 0, 1", "7, 7, 14", "15, 15, 30", "3, 4, 7"})
    void majorsAndMinorsIsTheSum(int white, int black, int expected) {
        assertEquals(expected, new Material(white, black, 8, 8).majorsAndMinors());
    }

    @ParameterizedTest
    @CsvSource({
            "8, 8, false",
            "4, 4, false",
            "4, 3, true",
            "3, 4, true",
            "0, 8, true",
            "8, 0, true",
            "0, 0, true"
    })
    void backRankSparseBelowFour(int white, int black, boolean expected) {
        assertEquals(expected, new Material(7, 7, white, black).backRankSparse());
    }

    @Test
    void extremeValidValues() {
        assertDoesNotThrow(() -> new Material(0, 0, 0, 0));
        assertDoesNotThrow(() -> new Material(15, 15, 8, 8));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 16, Integer.MIN_VALUE, Integer.MAX_VALUE})
    void piecesOutOfRangeAreRejected(int value) {
        assertThrows(IllegalArgumentException.class, () -> new Material(value, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Material(0, value, 0, 0));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 9, Integer.MIN_VALUE, Integer.MAX_VALUE})
    void backRankOutOfRangeIsRejected(int value) {
        assertThrows(IllegalArgumentException.class, () -> new Material(0, 0, value, 0));
        assertThrows(IllegalArgumentException.class, () -> new Material(0, 0, 0, value));
    }

    @Test
    void equality() {
        assertEquals(new Material(7, 7, 8, 8), Material.START);
        assertTrue(new Material(1, 2, 3, 4).equals(new Material(1, 2, 3, 4)));
        assertFalse(new Material(1, 2, 3, 4).equals(new Material(2, 1, 3, 4)));
    }
}
