package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportedGameTest {

    private static ImportedGame game(Opening opening) {
        return new ImportedGame("https://x", LocalDate.of(2024, 1, 31), Color.WHITE, "bob",
                GameOutcome.WIN, TimeClass.BLITZ, opening, 4, "1. e4 *");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Sicilian Defense: Najdorf Variation | Sicilian Defense",
            "French Defense | French Defense",
            "Queen's Gambit Declined: Exchange Variation, Positional line | Queen's Gambit Declined",
            "  Odd :  spaced | Odd",
            ": starts with colon | ''"
    })
    void familyIsTheNameBeforeTheColon(String name, String family) {
        assertEquals(family, ImportedGame.familyOf(name));
    }

    @Test
    void familyOfGame() {
        assertEquals("Sicilian Defense", game(new Opening("B90", "Sicilian Defense: Najdorf Variation")).openingFamily());
        assertEquals(ImportedGame.UNKNOWN_FAMILY, game(null).openingFamily());
        assertTrue(game(null).findOpening().isEmpty());
    }

    @Test
    void nullLinkBecomesEmpty() {
        var g = new ImportedGame(null, null, Color.BLACK, "bob", GameOutcome.DRAW, TimeClass.UNKNOWN, null, 0, "");
        assertEquals("", g.link());
    }

    @Test
    void validation() {
        assertThrows(NullPointerException.class, () -> ImportedGame.familyOf(null));
        assertThrows(NullPointerException.class,
                () -> new ImportedGame("", null, null, "bob", GameOutcome.WIN, TimeClass.BLITZ, null, 0, ""));
        assertThrows(NullPointerException.class,
                () -> new ImportedGame("", null, Color.WHITE, null, GameOutcome.WIN, TimeClass.BLITZ, null, 0, ""));
        assertThrows(NullPointerException.class,
                () -> new ImportedGame("", null, Color.WHITE, "bob", null, TimeClass.BLITZ, null, 0, ""));
        assertThrows(NullPointerException.class,
                () -> new ImportedGame("", null, Color.WHITE, "bob", GameOutcome.WIN, null, null, 0, ""));
        assertThrows(NullPointerException.class,
                () -> new ImportedGame("", null, Color.WHITE, "bob", GameOutcome.WIN, TimeClass.BLITZ, null, 0, null));
        assertThrows(IllegalArgumentException.class,
                () -> new ImportedGame("", null, Color.WHITE, "bob", GameOutcome.WIN, TimeClass.BLITZ, null, -1, ""));
    }
}
