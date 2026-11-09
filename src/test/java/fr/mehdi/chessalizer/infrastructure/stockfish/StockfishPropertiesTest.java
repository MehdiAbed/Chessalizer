package fr.mehdi.chessalizer.infrastructure.stockfish;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StockfishPropertiesTest {

    @Test
    void minimalValidValues() {
        assertDoesNotThrow(() -> new StockfishProperties("stockfish", 1, 1, 1));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void blankPathIsRejected(String path) {
        assertThrows(IllegalArgumentException.class, () -> new StockfishProperties(path, 16, 2, 128));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void nonPositiveNumbersAreRejected(int value) {
        assertThrows(IllegalArgumentException.class, () -> new StockfishProperties("sf", value, 2, 128));
        assertThrows(IllegalArgumentException.class, () -> new StockfishProperties("sf", 16, value, 128));
        assertThrows(IllegalArgumentException.class, () -> new StockfishProperties("sf", 16, 2, value));
    }
}
