package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.service.PgnParser;

import fr.mehdi.chessalizer.domain.service.OpeningStatsCalculator;

import fr.mehdi.chessalizer.domain.service.OpeningClassifier;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.GameOutcome;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.OpeningStats;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.GameSource;
import fr.mehdi.chessalizer.domain.port.GameSourceUnavailableException;
import fr.mehdi.chessalizer.domain.port.GameStore;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bibliothèque des parties d'un joueur : import depuis la source (Chess.com), stockage local,
 * reconnaissance des ouvertures et bilans par ouverture.
 */
@Service
public class GameLibrary {

    /** STRICT : refuse les dates impossibles (sinon 2024.02.30 deviendrait 2024-02-29). */
    private static final DateTimeFormatter PGN_DATE =
            DateTimeFormatter.ofPattern("uuuu.MM.dd").withResolverStyle(ResolverStyle.STRICT);

    private final GameSource source;
    private final GameStore store;
    private final OpeningClassifier classifier;
    private final Map<Username, PlayerGames> cache = new ConcurrentHashMap<>();

    public GameLibrary(GameSource source, GameStore store, OpeningClassifier classifier) {
        this.source = source;
        this.store = store;
        this.classifier = classifier;
    }

    /**
     * @param games   parties exploitables
     * @param skipped parties ignorées (variante type Chess960, sans résultat, sans coup, joueur absent…)
     */
    public record PlayerGames(List<ImportedGame> games, int skipped) {
        public PlayerGames {
            games = List.copyOf(games);
        }
    }

    /**
     * @param availableMonths  mois disponibles chez la source
     * @param downloadedMonths mois téléchargés lors de cet import
     * @param games            parties exploitables après import
     * @param skipped          parties ignorées
     */
    public record ImportReport(int availableMonths, int downloadedMonths, int games, int skipped) {
    }

    /**
     * Télécharge les mois absents du stockage, plus le dernier mois déjà stocké (il pouvait être
     * incomplet) et tous les mois plus récents.
     */
    public synchronized ImportReport importGames(Username player) {
        Objects.requireNonNull(player, "player");
        List<YearMonth> available = source.months(player);
        SortedSet<YearMonth> stored = store.months(player);
        YearMonth lastStored = stored.isEmpty() ? null : stored.last();

        int downloaded = 0;
        for (YearMonth month : available) {
            boolean refresh = lastStored != null && !month.isBefore(lastStored);
            if (!stored.contains(month) || refresh) {
                store.save(player, month, source.monthPgn(player, month));
                downloaded++;
            }
        }
        cache.remove(player);
        PlayerGames games = games(player);
        return new ImportReport(available.size(), downloaded, games.games().size(), games.skipped());
    }

    /**
     * La partie la plus récente du joueur. Avec {@code refresh}, l'import est d'abord rafraîchi (seuls le
     * dernier mois stocké et les plus récents sont retéléchargés) pour avoir la partie qui vient de finir ;
     * si la source est injoignable, on se contente des parties déjà stockées.
     */
    public Optional<ImportedGame> latestGame(Username player, boolean refresh) {
        Objects.requireNonNull(player, "player");
        if (refresh) {
            try {
                importGames(player);
            } catch (GameSourceUnavailableException e) {
                // pas de réseau : on garde les parties déjà importées
            }
        }
        return filter(player, null, null, null).stream().findFirst();
    }

    /** Parties stockées du joueur (lues une fois puis gardées en mémoire jusqu'au prochain import). */
    public PlayerGames games(Username player) {
        Objects.requireNonNull(player, "player");
        return cache.computeIfAbsent(player, this::load);
    }

    /** Bilans par ouverture, éventuellement filtrés par cadence (null = toutes). */
    public List<OpeningStats> openingStats(Username player, TimeClass timeClass) {
        return OpeningStatsCalculator.compute(filter(player, timeClass, null, null));
    }

    /** Parties filtrées, de la plus récente à la plus ancienne. Chaque filtre null est ignoré. */
    public List<ImportedGame> filter(Username player, TimeClass timeClass, String family, Color color) {
        return games(player).games().stream()
                .filter(g -> timeClass == null || g.timeClass() == timeClass)
                .filter(g -> family == null || g.openingFamily().equals(family))
                .filter(g -> color == null || g.color() == color)
                .sorted(Comparator.comparing(ImportedGame::date, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private PlayerGames load(Username player) {
        List<ImportedGame> games = new ArrayList<>();
        int skipped = 0;
        for (YearMonth month : store.months(player)) {
            for (PgnGame pgn : PgnSplitter.split(store.read(player, month))) {
                Optional<ImportedGame> game = toImportedGame(pgn, player);
                if (game.isPresent()) games.add(game.get());
                else skipped++;
            }
        }
        return new PlayerGames(games, skipped);
    }

    Optional<ImportedGame> toImportedGame(PgnGame pgn, Username player) {
        if (!isStandardChess(pgn)) return Optional.empty();

        Color color;
        String opponent;
        if (player.matches(pgn.header("White"))) {
            color = Color.WHITE;
            opponent = pgn.header("Black");
        } else if (player.matches(pgn.header("Black"))) {
            color = Color.BLACK;
            opponent = pgn.header("White");
        } else {
            return Optional.empty();
        }

        Optional<GameOutcome> outcome = GameOutcome.of(pgn.header("Result"), color);
        if (outcome.isEmpty()) return Optional.empty();

        List<String> sans;
        try {
            sans = PgnParser.extractSanMoves(pgn.movetext());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        if (sans.isEmpty()) return Optional.empty();

        OpeningClassifier.Classification opening = classifier.classify(sans);
        return Optional.of(new ImportedGame(
                pgn.header("Link"),
                parseDate(pgn.header("UTCDate") != null ? pgn.header("UTCDate") : pgn.header("Date")),
                color,
                opponent == null ? "?" : opponent,
                outcome.get(),
                TimeClass.fromTimeControl(pgn.header("TimeControl")),
                opening.opening(),
                opening.bookPlies(),
                pgn.raw()));
    }

    /** Écarte Chess960 et les parties partant d'une position personnalisée. */
    private static boolean isStandardChess(PgnGame pgn) {
        String variant = pgn.header("Variant");
        if (variant != null && !variant.equalsIgnoreCase("Standard")) return false;
        return !"1".equals(pgn.header("SetUp")) && pgn.header("FEN") == null;
    }

    static LocalDate parseDate(String pgnDate) {
        if (pgnDate == null) return null;
        try {
            return LocalDate.parse(pgnDate.trim(), PGN_DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
