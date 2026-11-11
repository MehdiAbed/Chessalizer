package fr.mehdi.chessalizer.domain.service;

import fr.mehdi.chessalizer.domain.model.Opening;
import fr.mehdi.chessalizer.domain.port.OpeningBook;
import fr.mehdi.chessalizer.infrastructure.openings.LichessOpeningBook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpeningClassifierTest {

    private static OpeningClassifier classifier;

    @BeforeAll
    static void load() {
        classifier = new OpeningClassifier(new LichessOpeningBook());
    }

    private static OpeningClassifier.Classification classify(String moves) {
        return classifier.classify(moves.isBlank() ? List.of() : List.of(moves.trim().split("\\s+")));
    }

    @Test
    void frenchDefense() {
        var c = classify("e4 e6 Qh5");
        assertEquals(new Opening("C00", "French Defense"), c.opening());
        assertEquals(2, c.bookPlies());
    }

    @Test
    void najdorfDeepLine() {
        var c = classify("e4 c5 Nf3 d6 d4 cxd4 Nxd4 Nf6 Nc3 a6 Qd3 Qc7 h4");
        assertEquals("B90", c.opening().eco());
        assertTrue(c.opening().name().contains("Najdorf"), c.opening().name());
        assertTrue(c.bookPlies() >= 10);
    }

    @Test
    void noMoves() {
        assertEquals(OpeningClassifier.Classification.NONE, classify(""));
    }

    @Test
    void wholeGameStaysInBook() {
        var c = classify("e4");
        assertEquals(1, c.bookPlies());
        assertEquals("B00", c.opening().eco());
    }

    @Test
    void illegalMoveAfterTheOpeningIsIgnored() {
        // le coup illisible arrive après la théorie : l'ouverture est quand même reconnue
        var c = classify("e4 e6 d4 d5 Ke7 Kz9");
        assertEquals("C00", c.opening().eco());
        assertTrue(c.bookPlies() >= 4);
    }

    @Test
    void unreadableFirstMoveGivesNoOpening() {
        var c = classify("zz9 e5");
        assertNull(c.opening());
        assertEquals(0, c.bookPlies());
    }

    @Test
    void longGameOnlyReplaysTheBookDepth() {
        // Book factice qui compte ses appels : on ne doit pas rejouer 200 demi-coups
        List<String> seen = new ArrayList<>();
        OpeningBook counting = new OpeningBook() {
            @Override
            public boolean contains(String fen) {
                seen.add(fen);
                return true;
            }

            @Override
            public Optional<Opening> name(String fen) {
                return Optional.empty();
            }

            @Override
            public int maxPlies() {
                return 6;
            }
        };
        List<String> moves = new ArrayList<>();
        for (int i = 0; i < 50; i++) moves.addAll(List.of("Nf3", "Nf6", "Ng1", "Ng8"));
        var c = new OpeningClassifier(counting).classify(moves);
        assertEquals(7, c.bookPlies());
        assertEquals(7, seen.size());
    }

    @Test
    void defaultMaxPliesDoesNotOverflow() {
        OpeningBook unlimited = new OpeningBook() {
            @Override
            public boolean contains(String fen) {
                return false;
            }

            @Override
            public Optional<Opening> name(String fen) {
                return Optional.empty();
            }
        };
        assertEquals(Integer.MAX_VALUE, unlimited.maxPlies());
        assertEquals(0, new OpeningClassifier(unlimited).classify(List.of("e4", "e5")).bookPlies());
    }

    @Test
    void nullIsRejected() {
        assertThrows(NullPointerException.class, () -> classifier.classify(null));
    }
}
