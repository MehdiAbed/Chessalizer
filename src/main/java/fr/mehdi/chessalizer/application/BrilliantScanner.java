package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.service.Moves;

import fr.mehdi.chessalizer.domain.service.PgnParser;

import fr.mehdi.chessalizer.domain.service.SacrificeDetector;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import fr.mehdi.chessalizer.domain.model.BrilliantMove;
import fr.mehdi.chessalizer.domain.model.BrilliantRule;
import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.domain.model.Username;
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
 * Cherche les coups brillants du joueur dans toutes ses parties, en arrière-plan :
 * <ol>
 *   <li>sans moteur : repère ses sacrifices hors théorie (quelques secondes) ;</li>
 *   <li>avec Stockfish : juge chaque sacrifice, des parties les plus récentes aux plus anciennes.</li>
 * </ol>
 * Les évaluations passent par {@link PositionEvaluator} : déjà calculées, elles ne sont pas refaites.
 */
@Service
public class BrilliantScanner {

    public enum State { NOT_STARTED, RUNNING, DONE, FAILED }

    /**
     * @param candidates sacrifices à juger (0 tant qu'ils ne sont pas encore repérés)
     * @param evaluated  sacrifices déjà jugés
     * @param found      coups brillants trouvés
     * @param stale      vrai si des parties ont été importées depuis la recherche
     * @param error      message en cas d'échec
     */
    public record Status(State state, int candidates, int evaluated, int found, boolean stale, String error) {
    }

    /** Un sacrifice du joueur, à juger par le moteur. */
    record Candidate(ImportedGame game, int ply, String san, String uci, String captureUci, String fenBefore,
                     String fenAfter, int sacrificed) {
    }

    private static final class Scan {
        volatile State state = State.RUNNING;
        volatile int candidates;
        volatile int evaluated;
        volatile String error;
        volatile GameLibrary.PlayerGames source;
        final List<BrilliantMove> found = new CopyOnWriteArrayList<>();
    }

    private final GameLibrary library;
    private final PositionEvaluator evaluator;
    private final Map<Username, Scan> scans = new ConcurrentHashMap<>();
    private final ExecutorService executor;

    public BrilliantScanner(GameLibrary library, PositionEvaluator evaluator) {
        this.library = library;
        this.evaluator = evaluator;
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "brilliant-scanner");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Lance la recherche si elle n'est pas en cours ou déjà faite sur les parties actuelles.
     * Une recherche terminée mais dépassée (nouvel import) ou échouée est relancée.
     */
    public synchronized Status start(Username player) {
        Objects.requireNonNull(player, "player");
        Scan existing = scans.get(player);
        if (existing != null) {
            boolean upToDate = existing.source == library.games(player);
            if (existing.state == State.RUNNING || (existing.state == State.DONE && upToDate)) {
                return status(player);
            }
        }
        Scan scan = new Scan();
        scans.put(player, scan);
        executor.submit(() -> run(player, scan));
        return status(player);
    }

    public Status status(Username player) {
        Objects.requireNonNull(player, "player");
        Scan scan = scans.get(player);
        if (scan == null) return new Status(State.NOT_STARTED, 0, 0, 0, false, null);
        boolean stale = scan.source != null && scan.source != library.games(player);
        return new Status(scan.state, scan.candidates, scan.evaluated, scan.found.size(), stale, scan.error);
    }

    /** Coups brillants trouvés (même pendant la recherche), du plus récent au plus ancien. */
    public List<BrilliantMove> results(Username player, TimeClass timeClass) {
        Objects.requireNonNull(player, "player");
        Scan scan = scans.get(player);
        if (scan == null) return List.of();
        return scan.found.stream()
                .filter(b -> timeClass == null || b.timeClass() == timeClass)
                .sorted(Comparator.comparing(BrilliantMove::date, Comparator.nullsLast(Comparator.<LocalDate>reverseOrder()))
                        .thenComparing(BrilliantMove::ply))
                .toList();
    }

    private void run(Username player, Scan scan) {
        try {
            scan.source = library.games(player);
            List<Candidate> candidates = new ArrayList<>();
            for (ImportedGame game : library.filter(player, null, null, null)) {  // du plus récent au plus ancien
                candidates.addAll(candidates(game));
            }
            scan.candidates = candidates.size();
            for (Candidate c : candidates) {
                if (Thread.currentThread().isInterrupted()) return;
                int before = evaluator.evaluate(c.fenBefore());
                int after = -evaluator.evaluate(c.fenAfter());
                scan.evaluated++;
                if (BrilliantRule.isBrilliant(c.sacrificed(), before, after)) {
                    ImportedGame g = c.game();
                    scan.found.add(new BrilliantMove(g.openingFamily(), g.color(), c.ply(), c.san(), c.uci(),
                            c.captureUci(), c.fenBefore(),
                            c.sacrificed(), before, after, g.outcome(), g.timeClass(), g.opponent(), g.date(),
                            g.link(), g.pgn()));
                }
            }
            scan.state = State.DONE;
        } catch (RuntimeException e) {
            scan.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            scan.state = State.FAILED;
        }
    }

    /** Sacrifices du joueur hors théorie dans une partie (sans moteur). */
    static List<Candidate> candidates(ImportedGame game) {
        List<String> sans;
        MoveList moves = new MoveList();
        try {
            sans = PgnParser.extractSanMoves(game.pgn());
            moves.loadFromSan(String.join(" ", sans));
        } catch (RuntimeException e) {
            return List.of();
        }
        List<Candidate> result = new ArrayList<>();
        Board board = new Board();
        int ply = 0;
        for (Move move : moves) {
            ply++;
            if (!board.legalMoves().contains(move)) break;
            boolean mine = (ply % 2 == 1) == (game.color() == Color.WHITE);
            if (mine && ply > game.bookPlies()) {
                int sacrificed = SacrificeDetector.sacrificedMaterial(board, move);
                if (BrilliantRule.isCandidate(sacrificed)) {
                    String fenBefore = board.getFen();
                    String captureUci = SacrificeDetector.captureReplyUci(board, move);
                    board.doMove(move);
                    result.add(new Candidate(game, ply, sans.get(ply - 1), Moves.uci(move), captureUci,
                            fenBefore, board.getFen(), sacrificed));
                    continue;
                }
            }
            board.doMove(move);
        }
        return result;
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
