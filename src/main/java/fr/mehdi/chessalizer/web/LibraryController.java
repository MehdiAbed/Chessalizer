package fr.mehdi.chessalizer.web;

import fr.mehdi.chessalizer.application.BrilliantScanner;
import fr.mehdi.chessalizer.application.CriticalSequenceScanner;
import fr.mehdi.chessalizer.domain.model.CriticalExercise;
import fr.mehdi.chessalizer.application.DeviationAnalyzer;
import fr.mehdi.chessalizer.domain.model.BrilliantMove;
import fr.mehdi.chessalizer.application.GameLibrary;
import fr.mehdi.chessalizer.application.RecentGames;
import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.DeviationGroup;
import fr.mehdi.chessalizer.domain.model.DeviationSummary;
import fr.mehdi.chessalizer.domain.model.MoveClassification;
import fr.mehdi.chessalizer.domain.model.GameOutcome;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.OpeningStats;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.PlayerNotFoundException;
import fr.mehdi.chessalizer.domain.port.GameSourceUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/** Import des parties Chess.com et bilans par ouverture. */
@RestController
@RequestMapping("/api/players/{username}")
public class LibraryController {

    private final GameLibrary library;
    private final DeviationAnalyzer deviations;
    private final BrilliantScanner brilliants;
    private final CriticalSequenceScanner critical;
    private final RecentGames recent;

    public LibraryController(GameLibrary library, DeviationAnalyzer deviations, BrilliantScanner brilliants,
                             CriticalSequenceScanner critical, RecentGames recent) {
        this.library = library;
        this.deviations = deviations;
        this.brilliants = brilliants;
        this.critical = critical;
        this.recent = recent;
    }

    /**
     * Les {@code count} dernières parties, lues directement chez Chess.com sans import (revue rapide).
     * Le client envoie ensuite chaque PGN à {@code POST /api/analysis}.
     */
    @GetMapping("/recent")
    public List<GameResponse> recentGames(@PathVariable String username, @RequestParam(defaultValue = "3") int count) {
        return recent.latest(Username.of(username), count).stream().map(GameResponse::from).toList();
    }

    /**
     * La dernière partie jouée (accès rapide), après un rafraîchissement de l'import.
     * Le client l'envoie ensuite à {@code POST /api/analysis} pour la revue coup par coup.
     */
    @PostMapping("/last-game")
    public org.springframework.http.ResponseEntity<GameResponse> lastGame(@PathVariable String username,
                                                                         @RequestParam(defaultValue = "true") boolean refresh) {
        return library.latestGame(Username.of(username), refresh)
                .map(g -> org.springframework.http.ResponseEntity.ok(GameResponse.from(g)))
                .orElse(org.springframework.http.ResponseEntity.notFound().build());
    }

    /** Lance la recherche des séquences critiques dans les {@code games} parties les plus récentes. */
    @PostMapping("/critical/scan")
    public CriticalSequenceScanner.Status scanCritical(@PathVariable String username,
                                                       @RequestParam(defaultValue = "20") int games) {
        return critical.start(Username.of(username), games);
    }

    /** État de la recherche et séquences critiques trouvées, de la partie la plus récente à la plus ancienne. */
    @GetMapping("/critical")
    public CriticalResponse criticalSequences(@PathVariable String username,
                                              @RequestParam(required = false) String timeClass) {
        Username player = Username.of(username);
        return new CriticalResponse(critical.status(player),
                critical.results(player, parseTimeClass(timeClass)).stream().map(ExerciseResponse::from).toList());
    }

    /** Lance (ou relance si de nouvelles parties ont été importées) la recherche des coups brillants. */
    @PostMapping("/brilliants/scan")
    public BrilliantScanner.Status scanBrilliants(@PathVariable String username) {
        return brilliants.start(Username.of(username));
    }

    /** État de la recherche et coups brillants trouvés jusqu'ici, du plus récent au plus ancien. */
    @GetMapping("/brilliants")
    public BrilliantsResponse brilliants(@PathVariable String username,
                                         @RequestParam(required = false) String timeClass) {
        Username player = Username.of(username);
        return new BrilliantsResponse(brilliants.status(player),
                brilliants.results(player, parseTimeClass(timeClass)).stream().map(BrilliantResponse::from).toList());
    }

    /** Ouvertures où le joueur sort lui-même de la théorie, de la plus fréquente à la moins fréquente. */
    @GetMapping("/deviations")
    public List<DeviationSummaryResponse> deviationSummaries(@PathVariable String username,
                                                             @RequestParam(required = false) String timeClass) {
        return deviations.summaries(Username.of(username), parseTimeClass(timeClass)).stream()
                .map(DeviationSummaryResponse::from).toList();
    }

    /** Coups de sortie de théorie d'une ouverture, jugés par Stockfish (les plus fréquents). */
    @GetMapping("/deviations/detail")
    public DeviationDetailResponse deviationDetail(@PathVariable String username,
                                                   @RequestParam String family,
                                                   @RequestParam String color,
                                                   @RequestParam(required = false) String timeClass,
                                                   @RequestParam(defaultValue = "true") boolean evaluate) {
        var report = deviations.detail(Username.of(username), family, parseColor(color), parseTimeClass(timeClass),
                evaluate);
        return new DeviationDetailResponse(report.evaluated(), report.engineError(),
                report.groups().stream().map(DeviationGroupResponse::from).toList());
    }

    /**
     * Télécharge les parties du joueur depuis Chess.com (seulement les mois nouveaux ou récents).
     * {@code last} : ne garder que les N dernières parties (absent = tout l'historique) ; le choix est mémorisé.
     */
    @PostMapping("/import")
    public GameLibrary.ImportReport importGames(@PathVariable String username,
                                                @RequestParam(required = false) Integer last) {
        return library.importGames(Username.of(username), last);
    }

    /** Bilans par ouverture, de la pire à la meilleure. {@code timeClass} : BULLET, BLITZ, RAPID, DAILY. */
    @GetMapping("/openings")
    public OpeningsResponse openings(@PathVariable String username,
                                     @RequestParam(required = false) String timeClass) {
        Username player = Username.of(username);
        TimeClass tc = parseTimeClass(timeClass);
        List<OpeningStatsResponse> stats = library.openingStats(player, tc).stream()
                .map(OpeningStatsResponse::from).toList();
        int games = stats.stream().mapToInt(OpeningStatsResponse::games).sum();
        return new OpeningsResponse(games, library.games(player).skipped(), library.importLimit(player), stats);
    }

    /** Parties du joueur, filtrables par famille d'ouverture, couleur et cadence. */
    @GetMapping("/games")
    public List<GameResponse> games(@PathVariable String username,
                                    @RequestParam(required = false) String family,
                                    @RequestParam(required = false) String color,
                                    @RequestParam(required = false) String timeClass) {
        return library.filter(Username.of(username), parseTimeClass(timeClass), family, parseColor(color)).stream()
                .map(GameResponse::from).toList();
    }

    private static Color parseColor(String value) {
        if (value == null || value.isBlank()) return null;
        return Color.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }

    private static TimeClass parseTimeClass(String value) {
        if (value == null || value.isBlank()) return null;
        return TimeClass.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badRequest(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(PlayerNotFoundException.class)
    ProblemDetail notFound(PlayerNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(GameSourceUnavailableException.class)
    ProblemDetail chessComUnavailable(GameSourceUnavailableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.getMessage());
    }

    /** {@code limit} : choix « N dernières parties » du dernier import ({@code null} = tout l'historique). */
    public record OpeningsResponse(int games, int skipped, Integer limit, List<OpeningStatsResponse> openings) {
    }

    public record OpeningStatsResponse(String family, Color color, int games, int wins, int draws, int losses,
                                       double score, boolean reliable, List<VariantResponse> variants) {
        static OpeningStatsResponse from(OpeningStats s) {
            var t = s.total();
            return new OpeningStatsResponse(s.family(), s.color(), t.games(), t.wins(), t.draws(), t.losses(),
                    t.score(), s.reliable(),
                    s.variants().stream().map(v -> new VariantResponse(v.eco(), v.name(), v.score().games(),
                            v.score().wins(), v.score().draws(), v.score().losses(), v.score().score())).toList());
        }
    }

    public record VariantResponse(String eco, String name, int games, int wins, int draws, int losses, double score) {
    }

    public record DeviationSummaryResponse(String family, Color color, int games, int deviations, double deviationRate,
                                           int distinctMoves, int wins, int draws, int losses, double score,
                                           double averageExitMove) {
        static DeviationSummaryResponse from(DeviationSummary s) {
            var sc = s.scoreAfterExit();
            return new DeviationSummaryResponse(s.family(), s.color(), s.games(), s.deviations(), s.deviationRate(),
                    s.distinctMoves(), sc.wins(), sc.draws(), sc.losses(), sc.score(), s.averageExitMove());
        }
    }

    public record CriticalResponse(CriticalSequenceScanner.Status status, List<ExerciseResponse> exercises) {
    }

    public record ExerciseResponse(LocalDate date, String opponent, GameOutcome outcome, TimeClass timeClass,
                                   String family, String link, String pgn, CriticalSequenceResponse sequence) {
        static ExerciseResponse from(CriticalExercise e) {
            return new ExerciseResponse(e.date(), e.opponent(), e.outcome(), e.timeClass(), e.family(), e.link(),
                    e.pgn(), CriticalSequenceResponse.from(e.sequence()));
        }
    }

    public record BrilliantsResponse(BrilliantScanner.Status status, List<BrilliantResponse> moves) {
    }

    /** {@code fen} est la position avant le coup ; {@code uci} et {@code captureUci} servent à dessiner les flèches. */
    public record BrilliantResponse(LocalDate date, Color color, String opponent, GameOutcome outcome,
                                    TimeClass timeClass, String family, String moveNumber, String san, String uci,
                                    String captureUci, int sacrificed, int cpBefore, int cpAfter, String fen,
                                    String link, String pgn) {
        static BrilliantResponse from(BrilliantMove b) {
            return new BrilliantResponse(b.date(), b.color(), b.opponent(), b.outcome(), b.timeClass(), b.family(),
                    b.moveNumber(), b.san(), b.uci(), b.captureUci(), b.sacrificed(), b.cpBefore(), b.cpAfter(),
                    b.fenBefore(), b.link(), b.pgn());
        }
    }

    public record DeviationDetailResponse(int evaluated, String engineError, List<DeviationGroupResponse> moves) {
    }

    /** {@code fen} est la position avant le coup ; {@code uci} et {@code theoryUci} servent à dessiner les flèches. */
    public record DeviationGroupResponse(String eco, String opening, String line, String moveNumber, String san,
                                         String uci, List<String> theoryMoves, List<String> theoryUci, int count,
                                         int wins, int draws, int losses, double score, Integer cpBefore,
                                         Integer cpAfter, Integer cpLoss, MoveClassification classification,
                                         Color color, String fen, List<String> links) {
        static DeviationGroupResponse from(DeviationGroup g) {
            var e = g.evaluation();
            var s = g.score();
            return new DeviationGroupResponse(
                    g.opening() == null ? null : g.opening().eco(),
                    g.opening() == null ? ImportedGame.UNKNOWN_FAMILY : g.opening().name(),
                    g.line(), g.moveNumber(), g.san(), g.uci(), g.theoryMoves(), g.theoryUci(), g.count(),
                    s.wins(), s.draws(), s.losses(), s.score(),
                    e == null ? null : e.cpBefore(), e == null ? null : e.cpAfter(),
                    e == null ? null : e.cpLoss(), e == null ? null : e.classification(),
                    g.color(), g.fenBefore(), g.links());
        }
    }

    public record GameResponse(LocalDate date, Color color, String opponent, GameOutcome outcome, TimeClass timeClass,
                               String eco, String opening, int bookPlies, String link, String pgn) {
        static GameResponse from(ImportedGame g) {
            return new GameResponse(g.date(), g.color(), g.opponent(), g.outcome(), g.timeClass(),
                    g.findOpening().map(o -> o.eco()).orElse(null),
                    g.findOpening().map(o -> o.name()).orElse(ImportedGame.UNKNOWN_FAMILY),
                    g.bookPlies(), g.link(), g.pgn());
        }
    }
}
