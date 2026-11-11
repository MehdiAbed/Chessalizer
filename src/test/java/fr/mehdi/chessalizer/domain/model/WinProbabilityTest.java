package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WinProbabilityTest {

    @ParameterizedTest
    @CsvSource({
            "0, 50.0",
            "100, 59.1",
            "-100, 40.9",
            "300, 75.1",
            "-250, 28.5",
            "1000, 97.5",
            "-1000, 2.5"
    })
    void lichessFormula(int cp, double expected) {
        assertEquals(expected, WinProbability.of(cp), 0.1);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 50, 137, 400, 1000, 100_000})
    void symmetric(int cp) {
        assertEquals(100.0, WinProbability.of(cp) + WinProbability.of(-cp), 1e-9);
    }

    @Test
    void boundedAndIncreasing() {
        double previous = -1;
        for (int cp = -2000; cp <= 2000; cp += 50) {
            double p = WinProbability.of(cp);
            assertTrue(p >= 0 && p <= 100);
            assertTrue(p > previous);
            previous = p;
        }
        assertTrue(WinProbability.of(Integer.MAX_VALUE) <= 100);
        assertTrue(WinProbability.of(Integer.MIN_VALUE) >= 0);
    }

    @Test
    void dropIsWhatTheErrorReallyCosts() {
        // de l'égalité à −2,5 : grosse perte
        assertEquals(21.5, WinProbability.drop(0, -250), 0.2);
        // de −4 à −6 dans une partie déjà perdue : perte faible
        assertTrue(WinProbability.drop(-400, -600) < 10);
        // même perte en centipions, impact très différent
        assertTrue(WinProbability.drop(0, -200) > 2 * WinProbability.drop(-600, -800));
    }

    @Test
    void dropIsNeverNegative() {
        assertEquals(0.0, WinProbability.drop(-300, 200));
        assertEquals(0.0, WinProbability.drop(0, 0));
    }
}
