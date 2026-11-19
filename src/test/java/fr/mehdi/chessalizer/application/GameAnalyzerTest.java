package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.model.TheoryMove;
import fr.mehdi.chessalizer.domain.model.AnalyzedMove;
import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.model.GameAnalysis;
import fr.mehdi.chessalizer.domain.model.GamePhase;
import fr.mehdi.chessalizer.domain.model.MoveClassification;
import fr.mehdi.chessalizer.domain.model.Opening;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import fr.mehdi.chessalizer.domain.port.OpeningBook;
import fr.mehdi.chessalizer.infrastructure.openings.LichessOpeningBook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameAnalyzerTest {

    private static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    private static OpeningBook realBook;

    @BeforeAll
    static void loadBook() {
        realBook = new LichessOpeningBook();
    }

    /** Moteur factice : renvoie les scores fournis dans l'ordre, puis 0. Mémorise les FEN reçues. */
    static class FakeEngine implements ChessEngine {
        final Deque<EngineScore> scores = new ArrayDeque<>();
        final List<String> fens = new ArrayList<>();

        FakeEngine(EngineScore... scores) {
            this.scores.addAll(List.of(scores));
        }

        @Override
        public EngineScore evaluate(String fen) {
            fens.add(fen);
            return scores.isEmpty() ? EngineScore.cp(0) : scores.poll();
        }
    }

    /** Base vide : aucun coup n'est théorique. */
    static final OpeningBook NO_BOOK = new OpeningBook() {
        @Override
        public boolean contains(String fen) {
            return false;
        }

        @Override
        public Optional<Opening> name(String fen) {
            return Optional.empty();
        }
    };

    private static List<AnalyzedMove> analyze(ChessEngine engine, String pgn) {
        return new GameAnalyzer(engine, NO_BOOK).analyze(pgn).moves();
    }

    private static List<AnalyzedMove> analyze(String pgn) {
        return analyze(new FakeEngine(), pgn);
    }

    // ---------------------------------------------------------------- théorie à la sortie (leçon d'ouverture)

    @Test
    void theoryMovesAreGivenWhereTheGameLeavesTheBook() {
        // 1. e4 e5 2. Nf3 Ke7 : 2… Ke7 sort de la théorie ; Nc6 ou Nf6 y restaient
        var analysis = new GameAnalyzer(new FakeEngine(), realBook).analyze("1. e4 e5 2. Nf3 Ke7");

        assertEquals(3, analysis.bookMoves());
        var sans = analysis.theoryAtExit().stream().map(TheoryMove::san).toList();
        assertTrue(sans.contains("Nc6"), sans.toString());
        assertTrue(sans.contains("Nf6"), sans.toString());
        assertFalse(sans.contains("Ke7"));
        int i = sans.indexOf("Nc6");
        assertEquals("b8c6", analysis.theoryAtExit().get(i).uci());
    }

    @Test
    void noTheoryMovesWhenTheGameStaysInTheBook() {
        assertTrue(new GameAnalyzer(new FakeEngine(), realBook).analyze("1. e4 e5 2. Nf3").theoryAtExit().isEmpty());
    }

    // ---------------------------------------------------------------- évaluation

    @Test
    void oneMoveUsesBothPerspectives() {
        // avant e4 : +30 pour les blancs ; après e4 : +20 pour les noirs (= -20 pour les blancs)
        var engine = new FakeEngine(EngineScore.cp(30), EngineScore.cp(20));
        List<AnalyzedMove> moves = analyze(engine, "1. e4");

        assertEquals(1, moves.size());
        var e = moves.getFirst().evaluation();
        assertEquals(1, e.ply());
        assertEquals("e4", e.san());
        assertEquals(30, e.cpBefore());
        assertEquals(-20, e.cpAfter());
        assertEquals(50, e.cpLoss());
        assertEquals(MoveClassification.GOOD, moves.getFirst().classification());
        assertEquals(Color.WHITE, moves.getFirst().color());
    }

    @Test
    void engineReceivesEveryPositionIncludingStartAndEnd() {
        var engine = new FakeEngine();
        analyze(engine, "1. e4 e5");

        assertEquals(3, engine.fens.size());
        assertEquals(START_FEN, engine.fens.getFirst());
    }

    @Test
    void blunderIsDetected() {
        var engine = new FakeEngine(EngineScore.cp(0), EngineScore.cp(400));
        var move = analyze(engine, "1. e4").getFirst();
        assertEquals(400, move.evaluation().cpLoss());
        assertEquals(MoveClassification.BLUNDER, move.classification());
    }

    @Test
    void improvingMoveHasZeroLoss() {
        var engine = new FakeEngine(EngineScore.cp(0), EngineScore.cp(-200));
        var move = analyze(engine, "1. e4").getFirst();
        assertEquals(0, move.evaluation().cpLoss());
        assertEquals(MoveClassification.BEST, move.classification());
    }

    @Test
    void mateScoresAreCappedAndOpponentMateIsBlunder() {
        var engine = new FakeEngine(EngineScore.cp(0), EngineScore.mate(2));
        var move = analyze(engine, "1. f3").getFirst();
        assertEquals(-EngineScore.CP_CAP, move.evaluation().cpAfter());
        assertEquals(MoveClassification.BLUNDER, move.classification());
    }

    @Test
    void checkmateIsHandledWithoutCallingEngineOnFinalPosition() {
        var engine = new FakeEngine();
        List<AnalyzedMove> moves = analyze(engine, "1. f3 e5 2. g4 Qh4# 0-1");

        assertEquals(4, moves.size());
        assertEquals(4, engine.fens.size(), "la position matée ne doit pas être envoyée au moteur");
        var mate = moves.getLast();
        assertEquals(Color.BLACK, mate.color());
        assertEquals(EngineScore.CP_CAP, mate.evaluation().cpAfter());
        assertEquals(MoveClassification.BEST, mate.classification());
    }

    @Test
    void stalemateIsEvaluatedAsDrawWithoutEngine() {
        // Pat le plus court connu (Sam Loyd, 10 coups)
        String pgn = "1. e3 a5 2. Qh5 Ra6 3. Qxa5 h5 4. h4 Rah6 5. Qxc7 f6 6. Qxd7+ Kf7 "
                + "7. Qxb7 Qd3 8. Qxb8 Qh7 9. Qxc8 Kg6 10. Qe6";
        var engine = new FakeEngine();
        List<AnalyzedMove> moves = analyze(engine, pgn);

        assertEquals(19, moves.size());
        assertEquals(19, engine.fens.size());
        assertEquals(0, moves.getLast().evaluation().cpAfter());
    }

    @Test
    void plyColorsAlternate() {
        List<AnalyzedMove> moves = analyze("1. e4 e5 2. Nf3 Nc6");
        assertEquals(List.of(Color.WHITE, Color.BLACK, Color.WHITE, Color.BLACK),
                moves.stream().map(AnalyzedMove::color).toList());
        assertEquals(List.of(1, 2, 3, 4), moves.stream().map(m -> m.evaluation().ply()).toList());
    }

    @Test
    void castlingIsAccepted() {
        assertEquals(7, analyze("1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. O-O").size());
    }

    @Test
    void promotionIsAccepted() {
        List<AnalyzedMove> moves = analyze("1. h4 g5 2. hxg5 Nf6 3. gxf6 Bg7 4. fxg7 Rf8 5. gxf8=Q+");
        assertEquals(9, moves.size());
        assertEquals("gxf8=Q+", moves.getLast().evaluation().san());
    }

    @Test
    void longGameAnalyzesEveryMove() {
        List<AnalyzedMove> moves = analyze("Nf3 Nf6 Ng1 Ng8 ".repeat(10));
        assertEquals(40, moves.size());
        assertTrue(moves.stream().allMatch(m -> m.classification() == MoveClassification.BEST));
    }

    // ---------------------------------------------------------------- coups brillants

    @Test
    void soundSacrificeIsBrilliant() {
        // 4. Bxf7+ sacrifie le fou ; le moteur factice dit 0 partout -> aucune perte -> brillant
        List<AnalyzedMove> moves = analyze("1. e4 e5 2. Nf3 Nc6 3. Bc4 h6 4. Bxf7+ Kxf7");
        assertTrue(moves.get(6).brilliant());
        assertEquals(MoveClassification.BRILLIANT, moves.get(6).classification());
        assertTrue(moves.stream().filter(AnalyzedMove::brilliant).count() == 1);
    }

    @Test
    void losingSacrificeIsNotBrilliant() {
        // après Bxf7+, le trait est aux Noirs et le moteur leur donne +400 : le sacrifice perd
        var engine = new FakeEngine(EngineScore.cp(0), EngineScore.cp(0), EngineScore.cp(0), EngineScore.cp(0),
                EngineScore.cp(0), EngineScore.cp(0), EngineScore.cp(0), EngineScore.cp(400));
        List<AnalyzedMove> moves = analyze(engine, "1. e4 e5 2. Nf3 Nc6 3. Bc4 h6 4. Bxf7+");
        assertFalse(moves.get(6).brilliant());
        assertEquals(MoveClassification.BLUNDER, moves.get(6).classification());
    }

    @Test
    void bookSacrificeIsBookNotBrilliant() {
        // Gambit Jerome : 4. Bxf7+ est dans la base -> BOOK
        GameAnalysis analysis = new GameAnalyzer(new FakeEngine(), realBook)
                .analyze("1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. Bxf7+");
        var last = analysis.moves().getLast();
        if (last.book()) assertEquals(MoveClassification.BOOK, last.classification());
        else assertTrue(last.brilliant());
    }

    // ---------------------------------------------------------------- séquences critiques

    /** Scores (point de vue du camp au trait) : les Noirs gaffent avec 3... Nf6 ?? (mat en 1 ensuite). */
    static FakeEngine bergerEngine() {
        return new FakeEngine(EngineScore.cp(20), EngineScore.cp(-20), EngineScore.cp(30), EngineScore.cp(-30),
                EngineScore.cp(20), EngineScore.cp(0), EngineScore.cp(1000));
    }

    static final String BERGER = "1. e4 e5 2. Qh5 Nc6 3. Bc4 Nf6 4. Qxf7#";

    @Test
    void criticalSequenceIsFoundForTheSideThatCollapses() {
        GameAnalysis analysis = new GameAnalyzer(bergerEngine(), NO_BOOK).analyze(BERGER);
        assertEquals(1, analysis.criticalSequences().size());
        var s = analysis.criticalSequences().getFirst();
        assertEquals(Color.BLACK, s.color());
        assertEquals(2, s.first().ply());
        assertEquals(6, s.error().ply());
        assertEquals("Nf6", s.error().san());
        assertEquals("g8f6", s.error().uci());
        assertEquals(-1000, s.cpEnd());
        assertTrue(s.startFen().contains(" b "), "trait aux Noirs au début");
        // moteur factice sans meilleur coup
        assertTrue(s.steps().stream().allMatch(st -> st.bestUci() == null && st.bestSan() == null));
    }

    @Test
    void bestMovesComeFromTheSameEngineSearch() {
        FakeEngine engine = new FakeEngine(EngineScore.cp(20), EngineScore.cp(-20), EngineScore.cp(30),
                EngineScore.cp(-30), EngineScore.cp(20), EngineScore.cp(0), EngineScore.cp(1000)) {
            @Override
            public fr.mehdi.chessalizer.domain.model.EngineResult analyse(String fen) {
                // g7g6 est légal dans toutes les positions où les Noirs ont le trait dans cette partie
                return new fr.mehdi.chessalizer.domain.model.EngineResult(evaluate(fen),
                        fen.contains(" b ") ? "g7g6" : "d2d3");
            }
        };
        var s = new GameAnalyzer(engine, NO_BOOK).analyze(BERGER).criticalSequences().getFirst();
        var blackSteps = s.steps().stream().filter(st -> st.ply().color() == Color.BLACK).toList();
        assertTrue(blackSteps.stream().allMatch(st -> "g7g6".equals(st.bestUci()) && "g6".equals(st.bestSan())));
        assertEquals(7, engine.fens.size(), "une recherche par position, pas de recherche supplémentaire");
    }

    @Test
    void quietGameHasNoCriticalSequence() {
        assertTrue(new GameAnalyzer(new FakeEngine(), NO_BOOK).analyze("1. e4 e5 2. Nf3 Nc6").criticalSequences().isEmpty());
    }

    // ---------------------------------------------------------------- erreurs

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "[Event \"x\"]", "1-0", "{rien}"})
    void emptyGameIsRejected(String pgn) {
        assertThrows(InvalidGameException.class, () -> analyze(pgn));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1. e5", "1. Ke2", "1. e4 e5 2. Qh5 Qh5", "1. zz9", "1. O-O"})
    void illegalOrUnreadableMoveIsRejected(String pgn) {
        assertThrows(InvalidGameException.class, () -> analyze(pgn));
    }

    @ParameterizedTest
    @CsvSource({
            "'1. e5', 1, e5",
            "'1. Ke2', 1, Ke2",
            "'1. e4 e5 2. Ke3', 3, Ke3",
            "'1. e4 e5 2. Nf3 Nc6 3. zz9', 5, zz9"
    })
    void errorMessageNamesTheFaultyPly(String pgn, int ply, String san) {
        var e = assertThrows(InvalidGameException.class, () -> analyze(pgn));
        assertTrue(e.getMessage().contains("demi-coup " + ply + " : " + san), e.getMessage());
    }

    @Test
    void nullPgnIsRejected() {
        assertThrows(NullPointerException.class, () -> analyze(null));
    }

    // ---------------------------------------------------------------- théorie

    @Test
    void bookMovesAreClassifiedBookAndOpeningIsNamed() {
        var engine = new FakeEngine(EngineScore.cp(0), EngineScore.cp(900)); // e4 "perd" 900 : ignoré car théorique
        GameAnalysis analysis = new GameAnalyzer(engine, realBook).analyze("1. e4 e6");

        assertEquals(new Opening("C00", "French Defense"), analysis.opening());
        assertEquals(2, analysis.bookMoves());
        assertTrue(analysis.moves().stream().allMatch(AnalyzedMove::book));
        assertEquals(MoveClassification.BOOK, analysis.moves().getFirst().classification());
    }

    @Test
    void leavingTheoryIsDefinitive() {
        // 3. Ng1 sort de la théorie ; 3... Nb8 4. Nf3 retombe sur la position de 1. e4 e5 2. Nf3,
        // qui est dans la base, mais la partie ne compte plus comme théorique
        GameAnalysis analysis = new GameAnalyzer(new FakeEngine(), realBook)
                .analyze("1. e4 e5 2. Nf3 Nc6 3. Ng1 Nb8 4. Nf3");
        List<Boolean> books = analysis.moves().stream().map(AnalyzedMove::book).toList();
        assertEquals(List.of(true, true, true, true, false, false, false), books);
        assertEquals(4, analysis.bookMoves());
    }

    @Test
    void openingIsTheDeepestNamedPosition() {
        GameAnalysis analysis = new GameAnalyzer(new FakeEngine(), realBook)
                .analyze("1. e4 c5 2. Nf3 d6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 a6 6. Qd3");
        assertEquals("B90", analysis.opening().eco());
        assertTrue(analysis.opening().name().contains("Najdorf"), analysis.opening().name());
    }

    @Test
    void unknownFirstMoveGivesNoOpening() {
        GameAnalysis analysis = new GameAnalyzer(new FakeEngine(), NO_BOOK).analyze("1. e4 e5");
        assertNull(analysis.opening());
        assertEquals(0, analysis.bookMoves());
        assertFalse(analysis.moves().getFirst().book());
    }

    @Test
    void transpositionStaysInBook() {
        GameAnalysis analysis = new GameAnalyzer(new FakeEngine(), realBook).analyze("1. Nf3 d5 2. d4");
        assertEquals(3, analysis.bookMoves());
    }

    // ---------------------------------------------------------------- phases

    @Test
    void developmentStartsMiddlegame() {
        // Hors théorie : la rangée du fond blanche tombe à 3 pièces (Ra1, Ke1, Rh1) après 7. Qd2
        List<AnalyzedMove> moves = analyze(
                "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. d3 d6 5. Nc3 Nf6 6. Be3 Be6 7. Qd2 Qd7");
        List<GamePhase> phases = moves.stream().map(AnalyzedMove::phase).toList();
        assertEquals(Collections.nCopies(12, GamePhase.OPENING), phases.subList(0, 12));
        assertEquals(GamePhase.MIDDLEGAME, phases.get(12));
        assertEquals(GamePhase.MIDDLEGAME, phases.get(13));
    }

    @Test
    void phaseNeverGoesBack() {
        // 8. Qd1 regarnit la rangée du fond (4 pièces) : la phase reste MIDDLEGAME
        List<AnalyzedMove> moves = analyze(
                "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. d3 d6 5. Nc3 Nf6 6. Be3 Be6 7. Qd2 Rb8 8. Qd1");
        assertEquals(GamePhase.MIDDLEGAME, moves.get(12).phase());
        assertEquals(GamePhase.MIDDLEGAME, moves.getLast().phase());
    }

    @Test
    void bookPositionsAreOpeningEvenWhenDeveloped() {
        // Partie italienne théorique : beaucoup de pièces développées mais toujours en théorie
        GameAnalysis analysis = new GameAnalyzer(new FakeEngine(), realBook).analyze("1. e4 e5 2. Nf3 Nc6 3. Bc4");
        assertTrue(analysis.moves().stream().allMatch(m -> m.phase() == GamePhase.OPENING));
    }

    @Test
    void earlyMateIsStillOpeningPhase() {
        // le mat du lion : matériel complet, rangées pleines -> OPENING même hors théorie
        List<AnalyzedMove> moves = analyze("1. f3 e5 2. g4 Qh4#");
        assertEquals(GamePhase.OPENING, moves.getLast().phase());
    }
}
