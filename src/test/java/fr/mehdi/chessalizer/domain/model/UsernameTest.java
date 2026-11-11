package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UsernameTest {

    @ParameterizedTest
    @CsvSource({
            "Hikaru, hikaru",
            "  MagnusCarlsen  , magnuscarlsen",
            "abc, abc",
            "a_b-c, a_b-c",
            "1234567890123456789012345, 1234567890123456789012345"
    })
    void validNamesAreNormalized(String raw, String expected) {
        assertEquals(expected, Username.of(raw).value());
        assertEquals(expected, Username.of(raw).toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "12345678901234567890123456", "with space", "../etc", "a/b", "a\\b",
            "é-accent", "dot.name", "semi;colon", "   "})
    void invalidNamesAreRejected(String raw) {
        assertThrows(IllegalArgumentException.class, () -> Username.of(raw));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void nullOrEmpty(String raw) {
        Class<? extends Throwable> expected = raw == null ? NullPointerException.class : IllegalArgumentException.class;
        assertThrows(expected, () -> Username.of(raw));
    }

    @Test
    void equalityIgnoresCase() {
        assertEquals(Username.of("Hikaru"), Username.of("HIKARU"));
    }

    @Test
    void matchesPlayerNamesIgnoringCaseAndSpaces() {
        Username u = Username.of("hikaru");
        assertTrue(u.matches("Hikaru"));
        assertTrue(u.matches(" HIKARU "));
        assertFalse(u.matches("Hikaru2"));
        assertFalse(u.matches(""));
        assertFalse(u.matches(null));
    }
}
