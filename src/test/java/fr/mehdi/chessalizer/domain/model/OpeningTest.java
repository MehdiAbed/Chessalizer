package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpeningTest {

    @ParameterizedTest
    @ValueSource(strings = {"A00", "B12", "C41", "D99", "E99"})
    void validEcoCodes(String eco) {
        assertDoesNotThrow(() -> new Opening(eco, "Name"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "F00", "a00", "A0", "A000", "AA0", " A00", "A00 "})
    void invalidEcoCodesAreRejected(String eco) {
        assertThrows(IllegalArgumentException.class, () -> new Opening(eco, "Name"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t"})
    void blankNameIsRejected(String name) {
        assertThrows(IllegalArgumentException.class, () -> new Opening("C41", name));
    }

    @Test
    void nullsAreRejected() {
        assertThrows(NullPointerException.class, () -> new Opening(null, "Name"));
        assertThrows(NullPointerException.class, () -> new Opening("C41", null));
    }

    @Test
    void equality() {
        assertEquals(new Opening("C41", "Philidor Defense"), new Opening("C41", "Philidor Defense"));
        assertFalse(new Opening("C41", "Philidor Defense").equals(new Opening("C42", "Philidor Defense")));
    }

    @Test
    void gameAnalysisFindOpening() {
        var opening = new Opening("C41", "Philidor Defense");
        assertEquals(opening, new GameAnalysis(opening, List.of()).findOpening().orElseThrow());
        assertTrue(new GameAnalysis(null, List.of()).findOpening().isEmpty());
    }
}
