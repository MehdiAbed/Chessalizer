package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.GameSourceUnavailableException;
import fr.mehdi.chessalizer.domain.port.PlayerNotFoundException;
import fr.mehdi.chessalizer.domain.service.OpeningClassifier;
import fr.mehdi.chessalizer.infrastructure.openings.LichessOpeningBook;
import fr.mehdi.chessalizer.infrastructure.storage.FileGameStore;
import fr.mehdi.chessalizer.infrastructure.storage.GameStorageProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecentGamesTest {

    private static LichessOpeningBook book;

    @TempDir
    Path dir;

    private GameLibraryTest.FakeSource source;
    private GameLibrary library;
    private RecentGames recent;
    private final Username me = Username.of("me_player");

    static final String MOVES = "1. e4 e5 2. Nf3 Nc6";

    @BeforeAll
    static void loadBook() {
        book = new LichessOpeningBook();
    }

    @BeforeEach
    void setUp() {
        source = new GameLibraryTest.FakeSource();
        library = new GameLibrary(source, new FileGameStore(new GameStorageProperties(dir.toString())),
                new OpeningClassifier(book));
        recent = new RecentGames(source, library);
    }

    static String game(String opponent) {
        return GameLibraryTest.game("me_player", opponent, "1-0", "180", MOVES);
    }

    @Test
    void lastGamesOfTheMonthNewestFirst() {
        // Chess.com range un mois de la plus ancienne à la plus récente
        source.months.put(YearMonth.of(2026, 11), game("a") + game("b") + game("c") + game("d"));
        List<ImportedGame> games = recent.latest(me, 3);
        assertEquals(List.of("d", "c", "b"), games.stream().map(ImportedGame::opponent).toList());
        assertEquals(List.of(YearMonth.of(2026, 11)), source.downloads, "un seul mois téléchargé");
    }

    static String gameAt(String opponent, String utcTime) {
        return GameLibraryTest.game("me_player", opponent, "1-0", "180", MOVES, "[UTCTime \"" + utcTime + "\"]");
    }

    @Test
    void chessComOrderNewestFirstIsHandled() {
        // ordre réel des fichiers Chess.com : la plus récente en tête
        source.months.put(YearMonth.of(2026, 11),
                gameAt("latest", "21:00:00") + gameAt("middle", "12:30:00") + gameAt("first", "08:05:00"));
        assertEquals(List.of("latest", "middle"),
                recent.latest(me, 2).stream().map(ImportedGame::opponent).toList());
    }

    @Test
    void timeOfDayDecidesInsideTheSameDate() {
        source.months.put(YearMonth.of(2026, 11),
                gameAt("noon", "12:00:00") + gameAt("evening", "20:00:00") + gameAt("morning", "09:00:00"));
        assertEquals(List.of("evening", "noon", "morning"),
                recent.latest(me, 3).stream().map(ImportedGame::opponent).toList());
        // même ordre côté bibliothèque importée
        library.importGames(me);
        assertEquals(List.of("evening", "noon", "morning"),
                library.filter(me, null, null, null).stream().map(ImportedGame::opponent).toList());
        assertEquals("evening", library.latestGame(me, false).orElseThrow().opponent());
    }

    @Test
    void previousMonthIsUsedWhenTheCurrentOneIsShort() {
        source.months.put(YearMonth.of(2026, 10), game("old1") + game("old2"));
        source.months.put(YearMonth.of(2026, 11), game("new"));
        List<ImportedGame> games = recent.latest(me, 3);
        assertEquals(List.of("new", "old2", "old1"), games.stream().map(ImportedGame::opponent).toList());
    }

    @Test
    void neverLooksBackMoreThanThreeMonths() {
        source.months.put(YearMonth.of(2026, 8), game("too-old"));
        source.months.put(YearMonth.of(2026, 9), "");
        source.months.put(YearMonth.of(2026, 10), "");
        source.months.put(YearMonth.of(2026, 11), "");
        List<ImportedGame> games = recent.latest(me, 3);
        assertTrue(games.isEmpty(), "août est le 4e mois en partant du plus récent : ignoré");
        assertEquals(3, source.downloads.size());
    }

    @Test
    void fewerGamesThanRequested() {
        source.months.put(YearMonth.of(2026, 11), game("only"));
        assertEquals(1, recent.latest(me, 3).size());
    }

    @Test
    void unusableGamesAreSkipped() {
        source.months.put(YearMonth.of(2026, 11), game("ok")
                + GameLibraryTest.game("me_player", "x", "*", "180", MOVES)          // sans résultat
                + GameLibraryTest.game("someone", "else", "1-0", "180", MOVES));   // pas ma partie
        List<ImportedGame> games = recent.latest(me, 3);
        assertEquals(1, games.size());
        assertEquals("ok", games.getFirst().opponent());
        assertEquals(Color.WHITE, games.getFirst().color());
        assertTrue(games.getFirst().pgn().contains("Nc6"));
    }

    @Test
    void nothingIsStored() throws Exception {
        source.months.put(YearMonth.of(2026, 11), game("a"));
        recent.latest(me, 1);
        try (var files = Files.list(dir)) {
            assertEquals(0, files.count(), "aucun fichier écrit : pas d'import");
        }
    }

    @Test
    void playerWithoutGames() {
        assertTrue(recent.latest(me, 3).isEmpty());
    }

    @Test
    void errorsArePropagated() {
        source.exists = false;
        assertThrows(PlayerNotFoundException.class, () -> recent.latest(me, 3));
    }

    @Test
    void countBounds() {
        source.months.put(YearMonth.of(2026, 11), game("a"));
        assertEquals(1, recent.latest(me, 1).size());
        assertEquals(1, recent.latest(me, RecentGames.MAX_COUNT).size());
        assertThrows(IllegalArgumentException.class, () -> recent.latest(me, 0));
        assertThrows(IllegalArgumentException.class, () -> recent.latest(me, RecentGames.MAX_COUNT + 1));
        assertThrows(NullPointerException.class, () -> recent.latest(null, 3));
    }

    // ---------------------------------------------------------------- dernière partie (avec import)

    @Test
    void latestGameRefreshesTheImport() {
        source.months.put(YearMonth.of(2026, 11), game("a") + game("b"));
        assertEquals("b", library.latestGame(me, true).orElseThrow().opponent());
        assertTrue(library.latestGame(Username.of("nobody"), false).isEmpty());
    }

    @Test
    void latestGameFallsBackToStoredGamesWhenOffline() {
        source.months.put(YearMonth.of(2026, 11), game("stored"));
        library.importGames(me);
        GameLibrary offline = new GameLibrary(new GameLibraryTest.FakeSource() {
            @Override
            public List<YearMonth> months(Username player) {
                throw new GameSourceUnavailableException("pas de réseau");
            }
        }, new FileGameStore(new GameStorageProperties(dir.toString())), new OpeningClassifier(book));
        assertEquals("stored", offline.latestGame(me, true).orElseThrow().opponent());
    }
}
