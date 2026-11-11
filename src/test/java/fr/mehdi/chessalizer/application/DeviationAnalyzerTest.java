package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.service.OpeningClassifier;

import fr.mehdi.chessalizer.domain.service.DeviationFinder;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.DeviationGroup;
import fr.mehdi.chessalizer.domain.model.DeviationSummary;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.model.MoveClassification;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import fr.mehdi.chessalizer.infrastructure.openings.LichessOpeningBook;
import fr.mehdi.chessalizer.infrastructure.storage.FileGameStore;
import fr.mehdi.chessalizer.infrastructure.storage.GameStorageProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeviationAnalyzerTest {

    private static LichessOpeningBook book;

    @TempDir
    Path dir;

    private GameLibraryTest.FakeSource source;
    private GameLibrary library;
    private final AtomicInteger engineCalls = new AtomicInteger();
    private ChessEngine engine;
    private final Username me = Username.of("me_player");

    /** Philidor : 3... Qe7 (sortie des Noirs) ; Italienne : 4. Ke2 (sortie des Blancs). */
    static final String PHILIDOR_QE7 = "1. e4 e5 2. Nf3 d6 3. d4 Qe7 4. dxe5";
    static final String PHILIDOR_H6 = "1. e4 e5 2. Nf3 d6 3. d4 h6 4. dxe5";
    static final String ITALIAN_KE2 = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. Ke2 Nf6";

    @BeforeAll
    static void loadBook() {
        book = new LichessOpeningBook();
    }

    @BeforeEach
    void setUp() {
        source = new GameLibraryTest.FakeSource();
        library = new GameLibrary(source, new FileGameStore(new GameStorageProperties(dir.toString())),
                new OpeningClassifier(book));
        engine = fen -> {
            engineCalls.incrementAndGet();
            // trait aux Blancs : +40 ; trait aux Noirs : -150 (donc +150 pour les Blancs)
            return fen.contains(" w ") ? EngineScore.cp(40) : EngineScore.cp(-150);
        };
    }

    private DeviationAnalyzer analyzer() {
        return new DeviationAnalyzer(library, new DeviationFinder(book), new PositionEvaluator(engine, new fr.mehdi.chessalizer.infrastructure.storage.InMemoryEvaluationCache()));
    }

    private void games(String... pgns) {
        source.months.put(YearMonth.of(2024, 1), String.join("", pgns));
        library.importGames(me);
    }

    private static String asBlack(String result, String moves) {
        return GameLibraryTest.game("opp", "me_player", result, "180", moves);
    }

    private static String asWhite(String result, String moves, String timeControl) {
        return GameLibraryTest.game("me_player", "opp", result, timeControl, moves);
    }

    @Test
    void summariesCountOnlyYourExitsAndSortByFrequency() {
        games(asBlack("1-0", PHILIDOR_QE7),
                asBlack("1-0", PHILIDOR_QE7),
                asBlack("0-1", PHILIDOR_H6),
                asBlack("1-0", "1. e4 e5 2. Nf3 d6 3. Qe2 Nf6"),   // sortie par l'adversaire
                asWhite("0-1", ITALIAN_KE2, "180"));

        List<DeviationSummary> summaries = analyzer().summaries(me, null);
        assertEquals(2, summaries.size());

        DeviationSummary philidor = summaries.getFirst();
        assertEquals("Philidor Defense", philidor.family());
        assertEquals(Color.BLACK, philidor.color());
        assertEquals(4, philidor.games());
        assertEquals(3, philidor.deviations());
        assertEquals(2, philidor.distinctMoves());
        assertEquals(1, philidor.scoreAfterExit().wins());
        assertEquals(2, philidor.scoreAfterExit().losses());
        assertEquals(3.0, philidor.averageExitMove(), 1e-9);

        assertEquals(Color.WHITE, summaries.get(1).color());
        assertEquals(1, summaries.get(1).deviations());
    }

    @Test
    void summariesFilterByTimeClass() {
        games(asBlack("1-0", PHILIDOR_QE7), asWhite("0-1", ITALIAN_KE2, "600"));
        assertEquals(1, analyzer().summaries(me, TimeClass.RAPID).size());
        assertEquals(Color.WHITE, analyzer().summaries(me, TimeClass.RAPID).getFirst().color());
        assertTrue(analyzer().summaries(me, TimeClass.BULLET).isEmpty());
    }

    @Test
    void detailGroupsSameMoveAndJudgesIt() {
        games(asBlack("1-0", PHILIDOR_QE7), asBlack("1-0", PHILIDOR_QE7), asBlack("0-1", PHILIDOR_H6));

        var report = analyzer().detail(me, "Philidor Defense", Color.BLACK, null, true);
        assertNull(report.engineError());
        assertEquals(2, report.groups().size());
        assertEquals(2, report.evaluated());

        DeviationGroup qe7 = report.groups().getFirst();
        assertEquals("Qe7", qe7.san());
        assertEquals(2, qe7.count());
        assertEquals("1. e4 e5 2. Nf3 d6 3. d4", qe7.line());
        assertTrue(qe7.theoryMoves().contains("exd4"));
        assertEquals("d8e7", qe7.uci());
        assertEquals(qe7.theoryMoves().size(), qe7.theoryUci().size());
        // avant : trait aux Noirs -150 ; après : trait aux Blancs +40 -> -40 pour les Noirs
        assertEquals(-150, qe7.evaluation().cpBefore());
        assertEquals(-40, qe7.evaluation().cpAfter());
        assertEquals(MoveClassification.BEST, qe7.evaluation().classification());
        assertEquals(List.of("https://www.chess.com/game/live/1"), qe7.links());
    }

    @Test
    void detailWithoutEvaluationDoesNotCallTheEngine() {
        games(asBlack("1-0", PHILIDOR_QE7));
        var report = analyzer().detail(me, "Philidor Defense", Color.BLACK, null, false);
        assertEquals(0, report.evaluated());
        assertNull(report.groups().getFirst().evaluation());
        assertEquals(0, engineCalls.get());
    }

    @Test
    void sharedPositionsAreEvaluatedOnce() {
        games(asBlack("1-0", PHILIDOR_QE7), asBlack("0-1", PHILIDOR_H6));
        var a = analyzer();
        a.detail(me, "Philidor Defense", Color.BLACK, null, true);
        // position avant commune + 2 positions après = 3 appels
        assertEquals(3, engineCalls.get());
        a.detail(me, "Philidor Defense", Color.BLACK, null, true);
        assertEquals(3, engineCalls.get(), "deuxième affichage servi par le cache");
    }

    @Test
    void engineFailureIsReportedNotThrown() {
        engine = fen -> {
            throw new IllegalStateException("Stockfish absent");
        };
        games(asBlack("1-0", PHILIDOR_QE7));
        var report = analyzer().detail(me, "Philidor Defense", Color.BLACK, null, true);
        assertNotNull(report.engineError());
        assertTrue(report.engineError().contains("Stockfish absent"));
        assertEquals(1, report.groups().size());
        assertNull(report.groups().getFirst().evaluation());
    }

    @Test
    void onlyTheMostFrequentGroupsAreEvaluated() {
        StringBuilder pgns = new StringBuilder();
        // 25 coups de sortie différents au 2e coup des Blancs : 1. e4 e5 2. <coup>
        String[] exits = {"Ke2", "Qh5", "Qf3", "Qg4", "a3", "a4", "b3", "b4", "c3", "d3", "g3", "h3", "h4",
                "Na3", "Nh3", "Ne2", "Bb5", "Bd3", "Be2", "Ba6", "Qe2", "f3", "g4", "Bc4", "Nc3"};
        for (String exit : exits) pgns.append(asWhite("1-0", "1. e4 e5 2. " + exit + " Nc6", "180"));
        games(pgns.toString());

        var report = analyzer().detail(me, "King's Pawn Game", Color.WHITE, null, true);
        int groups = report.groups().size();
        assertEquals(Math.min(groups, DeviationAnalyzer.MAX_EVALUATED), report.evaluated());
        assertTrue(report.groups().stream().skip(DeviationAnalyzer.MAX_EVALUATED).allMatch(g -> g.evaluation() == null));
    }

    @Test
    void cacheIsRefreshedAfterImport() {
        games(asBlack("1-0", PHILIDOR_QE7));
        var a = analyzer();
        var first = a.deviations(me);
        assertSame(first, a.deviations(me));
        games(asBlack("1-0", PHILIDOR_QE7), asBlack("1-0", PHILIDOR_H6));
        assertEquals(2, a.deviations(me).size());
    }

    @Test
    void unknownFamilyGivesEmptyDetail() {
        games(asBlack("1-0", PHILIDOR_QE7));
        var report = analyzer().detail(me, "Nope", Color.WHITE, null, true);
        assertTrue(report.groups().isEmpty());
        assertEquals(0, report.evaluated());
    }

    @Test
    void nullsAreRejected() {
        var a = analyzer();
        assertThrows(NullPointerException.class, () -> a.deviations(null));
        assertThrows(NullPointerException.class, () -> a.detail(me, null, Color.WHITE, null, true));
        assertThrows(NullPointerException.class, () -> a.detail(me, "x", null, null, true));
    }
}
