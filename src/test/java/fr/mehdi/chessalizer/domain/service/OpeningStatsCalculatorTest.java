package fr.mehdi.chessalizer.domain.service;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.GameOutcome;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.Opening;
import fr.mehdi.chessalizer.domain.model.OpeningStats;
import fr.mehdi.chessalizer.domain.model.ScoreCard;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpeningStatsCalculatorTest {

    static final Opening NAJDORF = new Opening("B90", "Sicilian Defense: Najdorf Variation");
    static final Opening DRAGON = new Opening("B70", "Sicilian Defense: Dragon Variation");
    static final Opening FRENCH = new Opening("C00", "French Defense");
    static final Opening ITALIAN = new Opening("C50", "Italian Game");

    static ImportedGame game(Opening opening, Color color, GameOutcome outcome) {
        return new ImportedGame("", null, color, "opp", outcome, TimeClass.BLITZ, opening, 4, "");
    }

    static List<ImportedGame> repeat(Opening o, Color c, int wins, int draws, int losses) {
        List<ImportedGame> games = new ArrayList<>();
        for (int i = 0; i < wins; i++) games.add(game(o, c, GameOutcome.WIN));
        for (int i = 0; i < draws; i++) games.add(game(o, c, GameOutcome.DRAW));
        for (int i = 0; i < losses; i++) games.add(game(o, c, GameOutcome.LOSS));
        return games;
    }

    @Test
    void empty() {
        assertTrue(OpeningStatsCalculator.compute(List.of()).isEmpty());
    }

    @Test
    void variantsAreGroupedByFamilyAndColor() {
        List<ImportedGame> games = new ArrayList<>();
        games.addAll(repeat(NAJDORF, Color.BLACK, 2, 0, 3));
        games.addAll(repeat(DRAGON, Color.BLACK, 1, 1, 0));
        games.addAll(repeat(NAJDORF, Color.WHITE, 1, 0, 0));

        List<OpeningStats> stats = OpeningStatsCalculator.compute(games);
        assertEquals(2, stats.size());

        OpeningStats blackSicilian = stats.stream().filter(s -> s.color() == Color.BLACK).findFirst().orElseThrow();
        assertEquals("Sicilian Defense", blackSicilian.family());
        assertEquals(new ScoreCard(3, 1, 3), blackSicilian.total());
        assertEquals(2, blackSicilian.variants().size());
        // variantes de la plus jouée à la moins jouée
        assertEquals(NAJDORF.name(), blackSicilian.variants().get(0).name());
        assertEquals(new ScoreCard(2, 0, 3), blackSicilian.variants().get(0).score());
        assertEquals("B70", blackSicilian.variants().get(1).eco());
    }

    @Test
    void reliableWorstFirstThenLowSampleByGames() {
        List<ImportedGame> games = new ArrayList<>();
        games.addAll(repeat(FRENCH, Color.BLACK, 1, 0, 5));    // fiable, 17 %
        games.addAll(repeat(ITALIAN, Color.WHITE, 5, 0, 1));   // fiable, 83 %
        games.addAll(repeat(NAJDORF, Color.BLACK, 0, 0, 2));   // peu de parties, 0 %
        games.addAll(repeat(DRAGON, Color.WHITE, 0, 0, 4));    // peu de parties, 4 parties

        List<OpeningStats> stats = OpeningStatsCalculator.compute(games);
        assertEquals(List.of("French Defense", "Italian Game", "Sicilian Defense", "Sicilian Defense"),
                stats.stream().map(OpeningStats::family).toList());
        assertEquals(Color.WHITE, stats.get(2).color(), "4 parties avant 2 parties");
        assertTrue(stats.get(0).reliable());
        assertTrue(!stats.get(3).reliable());
    }

    @Test
    void unknownOpeningIsItsOwnFamily() {
        List<OpeningStats> stats = OpeningStatsCalculator.compute(List.of(game(null, Color.WHITE, GameOutcome.LOSS)));
        assertEquals(ImportedGame.UNKNOWN_FAMILY, stats.getFirst().family());
        assertNull(stats.getFirst().variants().getFirst().eco());
        assertEquals(ImportedGame.UNKNOWN_FAMILY, stats.getFirst().variants().getFirst().name());
    }

    @Test
    void sameScoreIsSortedByGamesThenName() {
        List<ImportedGame> games = new ArrayList<>();
        games.addAll(repeat(ITALIAN, Color.WHITE, 3, 0, 3));
        games.addAll(repeat(FRENCH, Color.WHITE, 5, 0, 5));
        List<OpeningStats> stats = OpeningStatsCalculator.compute(games);
        assertEquals("French Defense", stats.getFirst().family());
    }

    @Test
    void nullIsRejected() {
        assertThrows(NullPointerException.class, () -> OpeningStatsCalculator.compute(null));
    }
}
