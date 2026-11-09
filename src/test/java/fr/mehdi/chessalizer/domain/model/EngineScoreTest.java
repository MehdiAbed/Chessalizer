package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EngineScoreTest {

    @ParameterizedTest
    @CsvSource({
            "0, 0",
            "34, 34",
            "-34, -34",
            "999, 999",
            "1000, 1000",
            "1001, 1000",
            "-999, -999",
            "-1000, -1000",
            "-1001, -1000",
            "2147483647, 1000",
            "-2147483648, -1000"
    })
    void centipawnScoreIsClampedToCap(int raw, int expected) {
        assertEquals(expected, EngineScore.cp(raw).toCentipawns());
    }

    @ParameterizedTest
    @CsvSource({
            "1, 1000",
            "12, 1000",
            "2147483647, 1000",
            "-1, -1000",
            "-12, -1000",
            "0, -1000"
    })
    void mateScoreIsConvertedToCap(int mateIn, int expected) {
        assertEquals(expected, EngineScore.mate(mateIn).toCentipawns());
    }

    @Test
    void negateKeepsKindAndFlipsValue() {
        assertEquals(EngineScore.cp(-34), EngineScore.cp(34).negate());
        assertEquals(EngineScore.mate(3), EngineScore.mate(-3).negate());
        assertEquals(EngineScore.cp(0), EngineScore.cp(0).negate());
    }

    @Test
    void negateTwiceIsIdentity() {
        EngineScore score = EngineScore.mate(5);
        assertEquals(score, score.negate().negate());
    }

    @Test
    void nullKindIsRejected() {
        assertThrows(NullPointerException.class, () -> new EngineScore(null, 0));
    }

    @Test
    void factoriesSetKind() {
        assertEquals(EngineScore.Kind.CP, EngineScore.cp(1).kind());
        assertEquals(EngineScore.Kind.MATE, EngineScore.mate(1).kind());
    }
}
