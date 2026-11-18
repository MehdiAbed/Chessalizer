package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.service.OpeningClassifier;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.GameOutcome;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.OpeningStats;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.GameSource;
import fr.mehdi.chessalizer.domain.port.PlayerNotFoundException;
import fr.mehdi.chessalizer.infrastructure.openings.LichessOpeningBook;
import fr.mehdi.chessalizer.infrastructure.storage.FileGameStore;
import fr.mehdi.chessalizer.infrastructure.storage.GameStorageProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameLibraryTest {

    private static OpeningClassifier classifier;

    @TempDir
    Path dir;

    private FakeSource source;
    private GameLibrary library;
    private final Username me = Username.of("me_player");

    @BeforeAll
    static void loadBook() {
        classifier = new OpeningClassifier(new LichessOpeningBook());
    }

    /** Fausse source : mois → PGN, et compte les téléchargements. */
    static class FakeSource implements GameSource {
        final Map<YearMonth, String> months = new LinkedHashMap<>();
        final List<YearMonth> downloads = new ArrayList<>();
        boolean exists = true;

        @Override
        public List<YearMonth> months(Username player) {
            if (!exists) throw new PlayerNotFoundException(player);
            return months.keySet().stream().sorted().toList();
        }

        @Override
        public String monthPgn(Username player, YearMonth month) {
            downloads.add(month);
            return months.getOrDefault(month, "");
        }
    }

    static String game(String white, String black, String result, String timeControl, String moves, String... extraHeaders) {
        StringBuilder sb = new StringBuilder();
        sb.append("[Event \"Live Chess\"]\n[Site \"Chess.com\"]\n[Date \"2024.01.15\"]\n");
        sb.append("[White \"").append(white).append("\"]\n[Black \"").append(black).append("\"]\n");
        sb.append("[Result \"").append(result).append("\"]\n[UTCDate \"2024.01.15\"]\n");
        sb.append("[TimeControl \"").append(timeControl).append("\"]\n");
        sb.append("[Link \"https://www.chess.com/game/live/1\"]\n");
        for (String h : extraHeaders) sb.append(h).append('\n');
        sb.append('\n').append(moves).append(' ').append(result).append("\n\n");
        return sb.toString();
    }

    static final String FRENCH = "1. e4 {[%clk 0:03:00]} 1... e6 {[%clk 0:03:00]} 2. d4 d5 3. Nc3 Bb4";
    static final String ITALIAN = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5";

    @BeforeEach
    void setUp() {
        source = new FakeSource();
        library = new GameLibrary(source, new FileGameStore(new GameStorageProperties(dir.toString())), classifier);
    }

    @Test
    void importClassifiesGamesFromThePlayerPointOfView() {
        source.months.put(YearMonth.of(2024, 1),
                game("Me_Player", "bob", "1-0", "180", ITALIAN)
                        + game("alice", "me_player", "1-0", "600", FRENCH));

        var report = library.importGames(me);
        assertEquals(new GameLibrary.ImportReport(1, 1, 2, 0, null), report);

        List<ImportedGame> games = library.games(me).games();
        ImportedGame italian = games.get(0);
        assertEquals(Color.WHITE, italian.color());
        assertEquals("bob", italian.opponent());
        assertEquals(GameOutcome.WIN, italian.outcome());
        assertEquals(TimeClass.BLITZ, italian.timeClass());
        assertEquals("Italian Game", italian.openingFamily());
        assertEquals(LocalDate.of(2024, 1, 15), italian.date());
        assertEquals("https://www.chess.com/game/live/1", italian.link());
        assertTrue(italian.pgn().contains("Bc5"));

        ImportedGame french = games.get(1);
        assertEquals(Color.BLACK, french.color());
        assertEquals(GameOutcome.LOSS, french.outcome());
        assertEquals(TimeClass.RAPID, french.timeClass());
        assertEquals("C15", french.opening().eco());
        assertEquals(6, french.bookPlies());
    }

    @Test
    void unusableGamesAreSkippedAndCounted() {
        source.months.put(YearMonth.of(2024, 1),
                game("me_player", "bob", "1-0", "180", ITALIAN)
                        + game("me_player", "bob", "1-0", "180", ITALIAN, "[Variant \"Chess960\"]")
                        + game("me_player", "bob", "1-0", "180", ITALIAN, "[SetUp \"1\"]", "[FEN \"8/8/8/8/8/8/8/K6k w - - 0 1\"]")
                        + game("me_player", "bob", "*", "180", ITALIAN)
                        + game("someone", "else", "1-0", "180", ITALIAN)
                        + game("me_player", "bob", "0-1", "180", "")
                        + game("me_player", "bob", "0-1", "180", "1. e4 (1. d4"));

        var report = library.importGames(me);
        assertEquals(1, report.games());
        assertEquals(6, report.skipped());
    }

    @Test
    void secondImportOnlyRefreshesLastStoredAndNewMonths() {
        source.months.put(YearMonth.of(2023, 11), game("me_player", "a", "1-0", "180", ITALIAN));
        source.months.put(YearMonth.of(2023, 12), game("me_player", "b", "1-0", "180", ITALIAN));
        library.importGames(me);
        assertEquals(List.of(YearMonth.of(2023, 12), YearMonth.of(2023, 11)), source.downloads);   // du plus récent au plus ancien

        source.downloads.clear();
        source.months.put(YearMonth.of(2024, 1), game("me_player", "c", "0-1", "180", FRENCH));
        var report = library.importGames(me);

        assertEquals(List.of(YearMonth.of(2024, 1), YearMonth.of(2023, 12)), source.downloads);
        assertEquals(new GameLibrary.ImportReport(3, 2, 3, 0, null), report);
    }

    @Test
    void importRefreshesTheCache() {
        source.months.put(YearMonth.of(2024, 1), game("me_player", "a", "1-0", "180", ITALIAN));
        library.importGames(me);
        assertEquals(1, library.games(me).games().size());

        source.months.put(YearMonth.of(2024, 1),
                game("me_player", "a", "1-0", "180", ITALIAN) + game("me_player", "b", "1-0", "180", ITALIAN));
        library.importGames(me);
        assertEquals(2, library.games(me).games().size());
    }

    @Test
    void unknownPlayerPropagates() {
        source.exists = false;
        assertThrows(PlayerNotFoundException.class, () -> library.importGames(me));
    }

    @Test
    void playerWithoutGames() {
        assertEquals(new GameLibrary.ImportReport(0, 0, 0, 0, null), library.importGames(me));
        assertTrue(library.openingStats(me, null).isEmpty());
    }

    @Test
    void statsAndFilters() {
        String month = game("me_player", "a", "0-1", "180", ITALIAN)
                + game("me_player", "b", "1/2-1/2", "60", ITALIAN)
                + game("x", "me_player", "1-0", "180", FRENCH);
        source.months.put(YearMonth.of(2024, 1), month);
        library.importGames(me);

        List<OpeningStats> all = library.openingStats(me, null);
        assertEquals(2, all.size());
        List<OpeningStats> bullet = library.openingStats(me, TimeClass.BULLET);
        assertEquals(1, bullet.size());
        assertEquals(1, bullet.getFirst().total().draws());

        assertEquals(2, library.filter(me, null, "Italian Game", null).size());
        assertEquals(1, library.filter(me, null, null, Color.BLACK).size());
        assertEquals(0, library.filter(me, TimeClass.RAPID, null, null).size());
        assertEquals(1, library.filter(me, TimeClass.BLITZ, "Italian Game", Color.WHITE).size());
    }

    @Test
    void gamesAreSortedMostRecentFirstWithUnknownDatesLast() {
        String month = game("me_player", "old", "1-0", "180", ITALIAN).replace("2024.01.15", "2024.01.02")
                + game("me_player", "nodate", "1-0", "180", ITALIAN).replace("2024.01.15", "????.??.??")
                + game("me_player", "new", "1-0", "180", ITALIAN).replace("2024.01.15", "2024.01.30");
        source.months.put(YearMonth.of(2024, 1), month);
        library.importGames(me);
        assertEquals(List.of("new", "old", "nodate"),
                library.filter(me, null, null, null).stream().map(ImportedGame::opponent).toList());
    }

    @Test
    void dateParsing() {
        assertEquals(LocalDate.of(2024, 1, 31), GameLibrary.parseDate("2024.01.31"));
        assertEquals(LocalDate.of(2024, 1, 31), GameLibrary.parseDate(" 2024.01.31 "));
        assertNull(GameLibrary.parseDate(null));
        assertNull(GameLibrary.parseDate("????.??.??"));
        assertNull(GameLibrary.parseDate("2024-01-31"));
        assertNull(GameLibrary.parseDate("2024.02.30"));
        assertNull(GameLibrary.parseDate("2023.02.29"));
        assertEquals(LocalDate.of(2024, 2, 29), GameLibrary.parseDate("2024.02.29"));
    }

    @Test
    void missingOpponentBecomesQuestionMark() {
        PgnGame pgn = PgnSplitter.split("[White \"me_player\"]\n[Result \"1-0\"]\n\n1. e4 e5 1-0").getFirst();
        ImportedGame g = library.toImportedGame(pgn, me).orElseThrow();
        assertEquals("?", g.opponent());
        assertNull(g.date());
        assertEquals(TimeClass.UNKNOWN, g.timeClass());
    }

    // --- import limité aux N dernières parties ---

    /** Partie du joueur contre {@code opponent} jouée à {@code day} (« 2024.01.15 »). */
    static String gameOn(String opponent, String day) {
        return game("me_player", opponent, "1-0", "180", ITALIAN).replace("2024.01.15", day);
    }

    /** 4 mois de 2 parties : oct. (a1 a2) … janv. (d1 d2), la plus récente étant d2. */
    private void fourMonthsOfTwoGames() {
        source.months.put(YearMonth.of(2023, 10), gameOn("a1", "2023.10.01") + gameOn("a2", "2023.10.02"));
        source.months.put(YearMonth.of(2023, 11), gameOn("b1", "2023.11.01") + gameOn("b2", "2023.11.02"));
        // ordre Chess.com : la plus récente en tête du fichier
        source.months.put(YearMonth.of(2023, 12), gameOn("c2", "2023.12.02") + gameOn("c1", "2023.12.01"));
        source.months.put(YearMonth.of(2024, 1), gameOn("d2", "2024.01.02") + gameOn("d1", "2024.01.01"));
    }

    private List<String> opponentsNewestFirst() {
        return library.filter(me, null, null, null).stream().map(ImportedGame::opponent).toList();
    }

    @Test
    void limitDownloadsOnlyTheMonthsNeededAndKeepsTheLatestGames() {
        fourMonthsOfTwoGames();
        var report = library.importGames(me, 3);

        assertEquals(List.of(YearMonth.of(2024, 1), YearMonth.of(2023, 12)), source.downloads);
        assertEquals(new GameLibrary.ImportReport(4, 2, 3, 0, 3), report);
        assertEquals(List.of("d2", "d1", "c2"), opponentsNewestFirst());
        assertEquals(3, library.importLimit(me));
        // games() reste chronologique
        assertEquals(List.of("c2", "d1", "d2"), library.games(me).games().stream().map(ImportedGame::opponent).toList());
    }

    @Test
    void limitExactlyFillingAMonthStopsThere() {
        fourMonthsOfTwoGames();
        library.importGames(me, 2);
        assertEquals(List.of(YearMonth.of(2024, 1)), source.downloads);
        assertEquals(List.of("d2", "d1"), opponentsNewestFirst());
    }

    @Test
    void limitLargerThanTheHistoryGivesEverything() {
        fourMonthsOfTwoGames();
        var report = library.importGames(me, 1000);
        assertEquals(4, report.downloadedMonths());
        assertEquals(8, report.games());
        assertEquals(1000, report.limit());
    }

    @Test
    void limitIsRememberedByThePlainImportAndLatestGame() {
        fourMonthsOfTwoGames();
        library.importGames(me, 3);
        source.downloads.clear();

        source.months.put(YearMonth.of(2024, 2), gameOn("e1", "2024.02.01"));
        var report = library.importGames(me);         // sans limite explicite : celle mémorisée

        assertEquals(3, report.limit());
        assertEquals(List.of(YearMonth.of(2024, 2), YearMonth.of(2024, 1)), source.downloads);
        assertEquals(List.of("e1", "d2", "d1"), opponentsNewestFirst());
        assertEquals("e1", library.latestGame(me, true).orElseThrow().opponent());
        assertEquals(3, library.games(me).games().size());
    }

    @Test
    void lowerLimitAfterAFullImportDownloadsNothingOld() {
        fourMonthsOfTwoGames();
        library.importGames(me, null);
        source.downloads.clear();

        var report = library.importGames(me, 1);
        assertEquals(List.of(YearMonth.of(2024, 1)), source.downloads);   // seul le dernier mois est rafraîchi
        assertEquals(1, report.games());
        assertEquals(List.of("d2"), opponentsNewestFirst());
    }

    @Test
    void backToTheWholeHistoryDownloadsTheOlderMonthsAndForgetsTheLimit() {
        fourMonthsOfTwoGames();
        library.importGames(me, 3);
        source.downloads.clear();

        var report = library.importGames(me, null);
        assertEquals(List.of(YearMonth.of(2024, 1), YearMonth.of(2023, 11), YearMonth.of(2023, 10)), source.downloads);
        assertEquals(new GameLibrary.ImportReport(4, 3, 8, 0, null), report);
        assertNull(library.importLimit(me));
        assertNull(library.importGames(me).limit());
    }

    @Test
    void limitCountsOnlyUsableGames() {
        source.months.put(YearMonth.of(2023, 12), gameOn("old", "2023.12.01"));
        source.months.put(YearMonth.of(2024, 1), gameOn("new", "2024.01.10")
                + gameOn("chess960", "2024.01.11").replace("[Event", "[Variant \"Chess960\"]\n[Event")
                + game("someone", "else", "1-0", "180", ITALIAN));
        var report = library.importGames(me, 2);

        assertEquals(List.of(YearMonth.of(2024, 1), YearMonth.of(2023, 12)), source.downloads);
        assertEquals(List.of("new", "old"), opponentsNewestFirst());
        assertEquals(2, report.skipped());
    }

    @Test
    void skippedGamesOutsideTheLimitAreNotCounted() {
        source.months.put(YearMonth.of(2023, 12), game("someone", "else", "1-0", "180", ITALIAN));
        source.months.put(YearMonth.of(2024, 1), gameOn("new", "2024.01.10"));
        library.importGames(me, null);
        assertEquals(1, library.games(me).skipped());
        assertEquals(0, library.importGames(me, 1).skipped());
    }

    @Test
    void invalidLimitIsRejectedBeforeAnyDownload() {
        fourMonthsOfTwoGames();
        assertThrows(IllegalArgumentException.class, () -> library.importGames(me, 0));
        assertThrows(IllegalArgumentException.class, () -> library.importGames(me, -5));
        assertTrue(source.downloads.isEmpty());
        assertNull(library.importLimit(me));
    }

    @Test
    void nullPlayerIsRejected() {
        assertThrows(NullPointerException.class, () -> library.importGames(null));
        assertThrows(NullPointerException.class, () -> library.games(null));
    }
}
