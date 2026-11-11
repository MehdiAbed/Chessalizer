package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimeClassTest {

    @ParameterizedTest
    @CsvSource({
            "0, BULLET",
            "60, BULLET",
            "120+1, BULLET",       // 120 + 40 = 160
            "179, BULLET",
            "180, BLITZ",          // limite exacte
            "100+2, BLITZ",        // 100 + 80 = 180
            "180+2, BLITZ",
            "300, BLITZ",
            "599, BLITZ",
            "600, RAPID",          // limite exacte
            "300+8, RAPID",        // 300 + 320 = 620
            "900+10, RAPID",
            "1800, RAPID",
            "1/86400, DAILY",
            "1/259200, DAILY",
            "' 180 ', BLITZ"
    })
    void classification(String timeControl, TimeClass expected) {
        assertEquals(expected, TimeClass.fromTimeControl(timeControl));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "-", "?", "abc", "180+", "+2", "180+2+1", "-60", "60+-1", "99999999999999999999"})
    void unknownFormats(String timeControl) {
        assertEquals(TimeClass.UNKNOWN, TimeClass.fromTimeControl(timeControl));
    }
}
