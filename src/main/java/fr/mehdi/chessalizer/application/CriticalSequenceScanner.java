package fr.mehdi.chessalizer.application;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import fr.mehdi.chessalizer.domain.model.CriticalExercise;
import fr.mehdi.chessalizer.domain.model.CriticalSequence;
import fr.mehdi.chessalizer.domain.model.EvaluatedPly;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.service.CriticalSequenceFinder;
import fr.mehdi.chessalizer.domain.service.Moves;
import fr.mehdi.chessalizer.domain.service.PgnParser;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Cherche, en arrière-plan, les séquences critiques du joueur dans ses N parties les plus récentes.
 * Chaque position de chaque partie est évaluée par Stockfish (via le cache de {@link PositionEvaluator}) :
 * c'est long la première fois (environ 40 s par partie), instantané ensuite.
 */
@Service
public class CriticalSequenceScanner {

    public static final int MAX_GAMES = 500;

    public enum State { NOT_STARTED, RUNNING, DONE, FAILED }

    /**
     * @param requestedGames nombre de parties récentes demandées
     * @param gamesTotal     parties réellement analysées (moins si le joueur en a moins)
     * @param gamesDone      parties déjà traitées
     * @param found          séquences trouvées
     * @param stale          vrai si de nouvelles parties ont été importées depuis
     * @param error          message en cas d'échec
     */
    public record Status(State state, int requestedGames, int gamesTotal, int gamesDone, int found, boolean stale,
                         String error) {
    }

    private static final class Scan {
        final int requested;
        volatile State state = State.RUNNING;
        volatile int total;
        volatile int done;
        volatile String error;
        volatile GameLibrary.PlayerGames source;
        final List<CriticalExercise> found = new CopyOnWriteArrayList<>();

        Scan(int requested) {
            this.requested = requested;
        }
    }

    private final GameLibrary library;
    private final PositionEvaluator evaluator;
    private final Map<Username, Scan> scans = new ConcurrentHashMap<>();
    private final ExecutorService executor;

    public CriticalSequenceScanner(GameLibrary library, PositionEvaluator evaluator) {
        this.library = library;
        this.evaluator = evaluator;
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "critical-sequence-scanner");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Lance la recherche sur les {@code games} parties les plus récentes, sauf si la même recherche est
     * en cours ou déjà faite sur les parties actuelles.
     */
    public synchronized Status start(Username player, int games) {
        Objects.requireNonNull(player, "player");
        if (games < 1 || games > MAX_GAMES) {
            throw new IllegalArgumentException("games must be between 1 and " + MAX_GAMES + ", got " + games);
        }
        Scan existing = scans.get(player);
        if (existing != null) {
            boolean upToDate = existing.source == library.games(player);
            if (existing.state == State.RUNNING) return status(player);
            if (existing.state == State.DONE && upToDate && existing.requested == games) return status(player);
        }
        Scan scan = new Scan(games);
        scans.put(player, scan);
        executor.submit(() -> run(player, scan));
        return status(player);
    }

    public Status status(Username player) {
        Objects.requireNonNull(player, "player");
        Scan scan = scans.get(player);
        if (scan == null) return new Status(State.NOT_STARTED, 0, 0, 0, 0, false, null);
        boolean stale = scan.source != null && scan.source != library.games(player);
        return new Status(scan.state, scan.requested, scan.total, scan.done, scan.found.size(), stale, scan.error);
    }

    /** Exercices trouvés (même pendant la recherche), de la partie la plus récente à la plus ancienne. */
    public List<CriticalExercise> results(Username player, TimeClass timeClass) {
        Objects.requireNonNull(player, "player");
        Scan scan = scans.get(player);
        if (scan == null) return List.of();
        return scan.found.stream()
                .filter(e -> timeClass == null || e.timeClass() == timeClass)
                .sorted(Comparator.comparing(CriticalExercise::date, Comparator.nullsLast(Comparator.<LocalDate>reverseOrder()))
                        .thenComparing(e -> e.sequence().first().ply()))
                .toList();
    }

    private void run(Username player, Scan scan) {
        try {
            scan.source = library.games(player);
            List<ImportedGame> games = library.filter(player, null, null, null);   // du plus récent au plus ancien
            games = games.subList(0, Math.min(scan.requested, games.size()));
            scan.total = games.size();
            for (ImportedGame game : games) {
                if (Thread.currentThread().isInterrupted()) return;
                for (CriticalSequence sequence : sequences(game)) {
                    scan.found.add(new CriticalExercise(sequence, game.openingFamily(), game.opponent(), game.outcome(),
                            game.timeClass(), game.date(), game.link(), game.pgn()));
                }
                scan.done++;
            }
            scan.state = State.DONE;
        } catch (RuntimeException e) {
            scan.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            scan.state = State.FAILED;
        }
    }

    /** Évalue toutes les positions de la partie puis cherche les séquences du joueur. */
    List<CriticalSequence> sequences(ImportedGame game) {
        List<EvaluatedPly> plies = evaluate(game);
        List<CriticalSequence> result = new ArrayList<>();
        for (CriticalSequence sequence : CriticalSequenceFinder.find(plies, game.color())) {
            List<CriticalSequence.Step> steps = new ArrayList<>();
            for (CriticalSequence.Step step : sequence.steps()) {
                String fen = step.ply().fenBefore();
                String best = evaluator.bestMove(fen);
                steps.add(step.withBest(Moves.sanOfUci(fen, best), best));
            }
            result.add(sequence.withSteps(steps));
        }
        return result;
    }

    /** Rejoue la partie et évalue chaque position ; liste vide si le PGN est illisible. */
    List<EvaluatedPly> evaluate(ImportedGame game) {
        List<String> sans;
        MoveList moves = new MoveList();
        try {
            sans = PgnParser.extractSanMoves(game.pgn());
            moves.loadFromSan(String.join(" ", sans));
        } catch (RuntimeException e) {
            return List.of();
        }
        Board board = new Board();
        List<String> fens = new ArrayList<>();
        List<String> ucis = new ArrayList<>();
        for (Move move : moves) {
            if (!board.legalMoves().contains(move)) break;
            fens.add(board.getFen());
            ucis.add(Moves.uci(move));
            board.doMove(move);
        }
        fens.add(board.getFen());                         // position finale

        int[] scores = new int[fens.size()];
        for (int i = 0; i < fens.size(); i++) scores[i] = evaluator.evaluate(fens.get(i));

        List<EvaluatedPly> plies = new ArrayList<>();
        for (int i = 0; i < ucis.size(); i++) {
            plies.add(new EvaluatedPly(i + 1, sans.get(i), ucis.get(i), fens.get(i), scores[i], -scores[i + 1],
                    i + 1 <= game.bookPlies()));
        }
        return plies;
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
