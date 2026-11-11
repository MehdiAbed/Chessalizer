package fr.mehdi.chessalizer.application;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.CriticalExercise;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import fr.mehdi.chessalizer.domain.service.OpeningClassifier;
import fr.mehdi.chessalizer.infrastructure.openings.LichessOpeningBook;
import fr.mehdi.chessalizer.infrastructure.storage.FileGameStore;
import fr.mehdi.chessalizer.infrastructure.storage.GameStorageProperties;
import fr.mehdi.chessalizer.infrastructure.storage.InMemoryEvaluationCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.YearMonth;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CriticalSequenceScannerTest {

    private static LichessOpeningBook book;

    /** 3... h6 sort de la théorie ; 4. Qe2 est la gaffe que le moteur factice punit. */
    static final String MOVES = "1. e4 e5 2. Nf3 Nc6 3. Bc4 h6 4. Qe2 Nf6";
    static String afterBlunder;

    @TempDir
    Path dir;

    private GameLibraryTest.FakeSource source;
    private GameLibrary library;
    private CriticalSequenceScanner scanner;
    private final AtomicInteger engineCalls = new AtomicInteger();
    private ChessEngine engine;
    private final Username me = Username.of("me_player");

    @BeforeAll
    static void setUpAll() {
        book = new LichessOpeningBook();
        MoveList moves = new MoveList();
        moves.loadFromSan("e4 e5 Nf3 Nc6 Bc4 h6 Qe2");
        Board board = new Board();
        for (Move m : moves) board.doMove(m);
        afterBlunder = board.getFen();
    }

    @BeforeEach
    void setUp() {
        source = new GameLibraryTest.FakeSource();
        library = new GameLibrary(source, new FileGameStore(new GameStorageProperties(dir.toString())),
                new OpeningClassifier(book));
        // après 4. Qe2, les Noirs (au trait) sont à +300 ; partout ailleurs, égalité
        engine = fen -> fen.equals(afterBlunder) ? EngineScore.cp(300) : EngineScore.cp(0);
    }

    @AfterEach
    void tearDown() {
        if (scanner != null) scanner.shutdown();
    }

    private CriticalSequenceScanner scanner() {
        scanner = new CriticalSequenceScanner(library, new PositionEvaluator(fen -> {
            engineCalls.incrementAndGet();
            return engine.evaluate(fen);
        }, new InMemoryEvaluationCache()));
        return scanner;
    }

    private void games(String... pgns) {
        source.months.put(YearMonth.of(2024, 1), String.join("", pgns));
        library.importGames(me);
    }

    private CriticalSequenceScanner.Status awaitDone(CriticalSequenceScanner s) {
        return assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            CriticalSequenceScanner.Status status;
            do {
                Thread.sleep(20);
                status = s.status(me);
            } while (status.state() == CriticalSequenceScanner.State.RUNNING);
            return status;
        });
    }

    @Test
    void notStartedByDefault() {
        var s = scanner();
        assertEquals(CriticalSequenceScanner.State.NOT_STARTED, s.status(me).state());
        assertTrue(s.results(me, null).isEmpty());
    }

    @Test
    void blunderOutsideTheoryBecomesAnExercise() {
        games(GameLibraryTest.game("me_player", "opp", "0-1", "180", MOVES));
        var s = scanner();
        s.start(me, 20);
        var status = awaitDone(s);

        assertEquals(CriticalSequenceScanner.State.DONE, status.state());
        assertEquals(20, status.requestedGames());
        assertEquals(1, status.gamesTotal());
        assertEquals(1, status.gamesDone());
        assertEquals(1, status.found());
        assertFalse(status.stale());
        assertNull(status.error());

        CriticalExercise e = s.results(me, null).getFirst();
        assertEquals(Color.WHITE, e.sequence().color());
        assertEquals(7, e.sequence().error().ply());
        assertEquals("Qe2", e.sequence().error().san());
        assertEquals(7, e.sequence().first().ply(), "les coups théoriques ne servent pas de début");
        assertEquals(-300, e.sequence().cpEnd());
        assertEquals("opp", e.opponent());
        assertEquals("Italian Game", e.family());
        assertTrue(e.pgn().contains("Qe2"));
        assertEquals(1, s.results(me, TimeClass.BLITZ).size());
        assertTrue(s.results(me, TimeClass.RAPID).isEmpty());
    }

    @Test
    void opponentGamesWithoutErrorGiveNothing() {
        engine = fen -> EngineScore.cp(0);
        games(GameLibraryTest.game("me_player", "opp", "1/2-1/2", "180", MOVES));
        var s = scanner();
        s.start(me, 10);
        assertEquals(0, awaitDone(s).found());
    }

    @Test
    void onlyTheMostRecentGamesAreAnalysed() {
        String older = GameLibraryTest.game("me_player", "old", "0-1", "180", MOVES).replace("2024.01.15", "2024.01.02");
        String newer = GameLibraryTest.game("me_player", "new", "0-1", "180", MOVES).replace("2024.01.15", "2024.01.30");
        games(older, newer);
        var s = scanner();
        s.start(me, 1);
        var status = awaitDone(s);
        assertEquals(1, status.gamesTotal());
        assertEquals("new", s.results(me, null).getFirst().opponent());
    }

    @Test
    void sameScanIsNotRestartedAndEvaluationsAreCached() {
        games(GameLibraryTest.game("me_player", "opp", "0-1", "180", MOVES));
        var s = scanner();
        s.start(me, 20);
        awaitDone(s);
        int calls = engineCalls.get();

        s.start(me, 20);
        assertEquals(calls, engineCalls.get(), "même recherche : rien n'est relancé");

        s.start(me, 30);                                     // autre nombre de parties : relance
        assertEquals(1, awaitDone(s).found());
        assertEquals(calls, engineCalls.get(), "positions déjà évaluées : servies par le cache");

        games(GameLibraryTest.game("me_player", "opp", "0-1", "180", MOVES),
                GameLibraryTest.game("me_player", "opp2", "0-1", "180", MOVES));
        assertTrue(s.status(me).stale());
    }

    @Test
    void engineFailureIsReported() {
        engine = fen -> {
            throw new IllegalStateException("Stockfish absent");
        };
        games(GameLibraryTest.game("me_player", "opp", "0-1", "180", MOVES));
        var s = scanner();
        s.start(me, 5);
        var status = awaitDone(s);
        assertEquals(CriticalSequenceScanner.State.FAILED, status.state());
        assertEquals("Stockfish absent", status.error());
    }

    @Test
    void invalidArguments() {
        var s = scanner();
        assertThrows(IllegalArgumentException.class, () -> s.start(me, 0));
        assertThrows(IllegalArgumentException.class, () -> s.start(me, CriticalSequenceScanner.MAX_GAMES + 1));
        assertThrows(NullPointerException.class, () -> s.start(null, 5));
        assertThrows(NullPointerException.class, () -> s.status(null));
        assertThrows(NullPointerException.class, () -> s.results(null, null));
    }
}
