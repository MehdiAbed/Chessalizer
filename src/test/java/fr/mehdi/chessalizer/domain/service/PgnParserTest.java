package fr.mehdi.chessalizer.domain.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PgnParserTest {

    @Test
    void fullPgnWithHeadersCommentsAndResult() {
        String pgn = """
                [Event "Casual"]
                [White "A"]
                [Black "B"]
                [Result "1-0"]

                1. e4 {meilleur coup} e5 2. Nf3 Nc6 3. Bb5 a6 1-0
                """;
        assertEquals(List.of("e4", "e5", "Nf3", "Nc6", "Bb5", "a6"), PgnParser.extractSanMoves(pgn));
    }

    @Test
    void bareMovesWithoutNumbers() {
        assertEquals(List.of("e4", "e5"), PgnParser.extractSanMoves("e4 e5"));
    }

    @Test
    void moveNumbersAttachedToMoves() {
        assertEquals(List.of("e4", "e5", "Nf3"), PgnParser.extractSanMoves("1.e4 e5 2.Nf3"));
    }

    @Test
    void blackMoveNumberWithEllipsis() {
        assertEquals(List.of("e4", "e5"), PgnParser.extractSanMoves("1. e4 {c} 1... e5"));
    }

    @Test
    void nestedVariationsAreRemoved() {
        assertEquals(List.of("e4", "e5", "Nf3"),
                PgnParser.extractSanMoves("1. e4 e5 (1... c5 2. Nf3 (2. c3 d5) d6) 2. Nf3"));
    }

    @Test
    void nagsAndAnnotationsAreRemoved() {
        assertEquals(List.of("e4", "e5", "Qh5", "Nc6"),
                PgnParser.extractSanMoves("1. e4! e5 $1 2. Qh5?! Nc6!!"));
    }

    @Test
    void lineCommentsAreRemoved() {
        assertEquals(List.of("e4", "e5"), PgnParser.extractSanMoves("1. e4 ; commentaire e9\n e5"));
    }

    @Test
    void multilineBraceComment() {
        assertEquals(List.of("e4", "e5"), PgnParser.extractSanMoves("1. e4 {sur\nplusieurs\nlignes} e5"));
    }

    @Test
    void castlingCaptureCheckAndPromotionAreKept() {
        assertEquals(List.of("O-O", "O-O-O", "exd5", "Qxf7#", "e8=Q+"),
                PgnParser.extractSanMoves("O-O O-O-O exd5 Qxf7# e8=Q+"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1-0", "0-1", "1/2-1/2", "*"})
    void everyResultTokenIsRemoved(String result) {
        assertEquals(List.of("e4"), PgnParser.extractSanMoves("1. e4 " + result));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\n\t", "[Event \"x\"]", "{seulement un commentaire}", "1-0", "*"})
    void noMoves(String pgn) {
        assertTrue(PgnParser.extractSanMoves(pgn).isEmpty());
    }

    @Test
    void windowsLineEndings() {
        assertEquals(List.of("e4", "e5"), PgnParser.extractSanMoves("[Event \"x\"]\r\n\r\n1. e4 e5\r\n"));
    }

    @Test
    void unclosedVariationIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> PgnParser.extractSanMoves("1. e4 (1. d4"));
    }

    @Test
    void unmatchedClosingParenthesisIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> PgnParser.extractSanMoves("1. e4 ) e5"));
    }

    @Test
    void nullIsRejected() {
        assertThrows(NullPointerException.class, () -> PgnParser.extractSanMoves(null));
    }

    @Test
    void resultIsImmutable() {
        List<String> moves = PgnParser.extractSanMoves("e4");
        assertThrows(UnsupportedOperationException.class, () -> moves.add("e5"));
    }
}
