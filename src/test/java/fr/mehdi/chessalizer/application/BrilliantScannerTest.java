package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.service.OpeningClassifier;

import fr.mehdi.chessalizer.domain.model.BrilliantMove;
import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.model.GameOutcome;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import fr.mehdi.chessalizer.infrastructure.openings.LichessOpeningBook;
import fr.mehdi.chessalizer.infrastructure.storage.FileGameStore;
import fr.mehdi.chessalizer.infrastructure.storage.GameStorageProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BrilliantScannerTest {

    private static LichessOpeningBook book;

    @TempDir
    Path dir;

    private GameLibraryTest.FakeSource source;
    private GameLibrary library;
    private ChessEngine engine = fen -> EngineScore.cp(0);
    private final AtomicInteger engineCalls = new AtomicInteger();
    private BrilliantScanner scanner;
    private final Username me = Username.of("me_player");

    /** 4. Bxf7+ : le fou blanc se sacrifie sur f7 (hors théorie ici : 3... h6 n'est pas une ligne connue). */
    static final String BXF7 = "1. e4 e5 2. Nf3 Nc6 3. Bc4 h6 4. Bxf7+ Kxf7";
    /** Aucun sacrifice. */
    static final String QUIET = "1. d4 d5 2. c4 e6 3. Nc3 Nf6";

    @BeforeAll
    static void loadBook() {
        book = new LichessOpeningBook();
    }

    @BeforeEach
    void setUp() {
        source = new GameLibraryTest.FakeSource();
        library = new GameLibrary(source, new FileGameStore(new GameStorageProperties(dir.toString())),
                new OpeningClassifier(book));
    }

    @AfterEach
    void tearDown() {
        if (scanner != null) scanner.shutdown();
    }

    private BrilliantScanner scanner() {
        scanner = new BrilliantScanner(library, new PositionEvaluator(fen -> {
            engineCalls.incrementAndGet();
            return engine.evaluate(fen);
        }, new fr.mehdi.chessalizer.infrastructure.storage.InMemoryEvaluationCache()));
        return scanner;
    }

    private void games(String... pgns) {
        source.months.put(YearMonth.of(2024, 1), String.join("", pgns));
        library.importGames(me);
    }

    private BrilliantScanner.Status awaitDone(BrilliantScanner s) {
        return assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            BrilliantScanner.Status status;
            do {
                Thread.sleep(20);
                status = s.status(me);
            } while (status.state() == BrilliantScanner.State.RUNNING);
            return status;
        });
    }

    @Test
    void candidatesAreYourSacrificesOutsideTheory() {
        var g = new ImportedGame("", null, Color.WHITE, "o", GameOutcome.WIN, TimeClass.BLITZ, null, 5,
                "1. e4 e5 2. Nf3 Nc6 3. Bc4 h6 4. Bxf7+ Kxf7");
        List<BrilliantScanner.Candidate> candidates = BrilliantScanner.candidates(g);
        assertEquals(1, candidates.size());
        assertEquals(7, candidates.getFirst().ply());
        assertEquals("Bxf7+", candidates.getFirst().san());
        assertEquals(200, candidates.getFirst().sacrificed());
        assertEquals("c4f7", candidates.getFirst().uci());
        assertEquals("e8f7", candidates.getFirst().captureUci(), "le roi noir peut prendre le fou");

        // même partie vue des Noirs : ce n'est pas leur sacrifice
        var asBlack = new ImportedGame("", null, Color.BLACK, "o", GameOutcome.LOSS, TimeClass.BLITZ, null, 5, g.pgn());
        assertTrue(BrilliantScanner.candidates(asBlack).isEmpty());

        // coup théorique : ignoré
        var inBook = new ImportedGame("", null, Color.WHITE, "o", GameOutcome.WIN, TimeClass.BLITZ, null, 7, g.pgn());
        assertTrue(BrilliantScanner.candidates(inBook).isEmpty());

        // PGN illisible
        var broken = new ImportedGame("", null, Color.WHITE, "o", GameOutcome.WIN, TimeClass.BLITZ, null, 0, "1. e4 (");
        assertTrue(BrilliantScanner.candidates(broken).isEmpty());
    }

    @Test
    void notStartedByDefault() {
        var status = scanner().status(me);
        assertEquals(BrilliantScanner.State.NOT_STARTED, status.state());
        assertTrue(scanner.results(me, null).isEmpty());
    }

    @Test
    void soundSacrificeIsFoundAsBrilliant() {
        games(GameLibraryTest.game("me_player", "opp", "1-0", "180", BXF7), GameLibraryTest.game("me_player", "x", "1-0", "180", QUIET));
        var s = scanner();
        s.start(me);
        var status = awaitDone(s);

        assertEquals(BrilliantScanner.State.DONE, status.state());
        assertEquals(1, status.candidates());
        assertEquals(1, status.evaluated());
        assertEquals(1, status.found());
        assertFalse(status.stale());
        assertNull(status.error());

        BrilliantMove b = s.results(me, null).getFirst();
        assertEquals("Bxf7+", b.san());
        assertEquals("4.", b.moveNumber());
        assertEquals(200, b.sacrificed());
        assertEquals("c4f7", b.uci());
        assertEquals("e8f7", b.captureUci());
        assertEquals(Color.WHITE, b.color());
        assertEquals("opp", b.opponent());
        assertTrue(b.pgn().contains("Bxf7+"));
        assertTrue(s.results(me, TimeClass.RAPID).isEmpty());
        assertEquals(1, s.results(me, TimeClass.BLITZ).size());
    }

    @Test
    void unsoundSacrificeIsNotBrilliant() {
        // après le sacrifice, l'adversaire (trait aux Noirs) est à +300 : le sacrifice perd
        engine = fen -> fen.contains(" b ") ? EngineScore.cp(300) : EngineScore.cp(0);
        games(GameLibraryTest.game("me_player", "opp", "1-0", "180", BXF7));
        var s = scanner();
        s.start(me);
        var status = awaitDone(s);
        assertEquals(1, status.candidates());
        assertEquals(0, status.found());
    }

    @Test
    void doneScanIsNotRestartedUntilNewGames() {
        games(GameLibraryTest.game("me_player", "opp", "1-0", "180", BXF7));
        var s = scanner();
        s.start(me);
        awaitDone(s);
        int calls = engineCalls.get();

        s.start(me);
        assertEquals(BrilliantScanner.State.DONE, s.status(me).state());
        assertEquals(calls, engineCalls.get(), "pas de nouvelle recherche");

        games(GameLibraryTest.game("me_player", "opp", "1-0", "180", BXF7),
                GameLibraryTest.game("me_player", "opp2", "1-0", "180", BXF7));
        assertTrue(s.status(me).stale());
        s.start(me);
        var status = awaitDone(s);
        assertEquals(2, status.found());
        assertFalse(status.stale());
        assertEquals(calls, engineCalls.get(), "positions identiques : servies par le cache");
    }

    @Test
    void runningScanIsNotDuplicated() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        engine = fen -> {
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return EngineScore.cp(0);
        };
        games(GameLibraryTest.game("me_player", "opp", "1-0", "180", BXF7));
        var s = scanner();
        assertEquals(BrilliantScanner.State.RUNNING, s.start(me).state());
        assertEquals(BrilliantScanner.State.RUNNING, s.start(me).state());
        release.countDown();
        assertEquals(1, awaitDone(s).found());
    }

    @Test
    void engineFailureIsReported() {
        engine = fen -> {
            throw new IllegalStateException("Stockfish absent");
        };
        games(GameLibraryTest.game("me_player", "opp", "1-0", "180", BXF7));
        var s = scanner();
        s.start(me);
        var status = awaitDone(s);
        assertEquals(BrilliantScanner.State.FAILED, status.state());
        assertEquals("Stockfish absent", status.error());

        // une recherche échouée peut être relancée
        engine = fen -> EngineScore.cp(0);
        s.start(me);
        assertEquals(BrilliantScanner.State.DONE, awaitDone(s).state());
    }

    @Test
    void nullsAreRejected() {
        var s = scanner();
        assertThrows(NullPointerException.class, () -> s.start(null));
        assertThrows(NullPointerException.class, () -> s.status(null));
        assertThrows(NullPointerException.class, () -> s.results(null, null));
    }
}
