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
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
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
    public record ImportReport(int availableMonths, int downloadedMonths, int games, int skipped, Integer limit) {
    }

    /** Réimporte avec le choix « N dernières parties » du dernier import (tout l'historique s'il n'y en a pas). */
    public ImportReport importGames(Username player) {
        Objects.requireNonNull(player, "player");
        OptionalInt limit = store.importLimit(player);
        return importGames(player, limit.isPresent() ? limit.getAsInt() : null);
    }

    /**
     * Télécharge les mois absents du stockage, plus le dernier mois déjà stocké (il pouvait être
     * incomplet) et tous les mois plus récents. Avec {@code limit}, on remonte du mois le plus récent
     * au plus ancien et on s'arrête dès que les mois parcourus contiennent {@code limit} parties
     * exploitables : seules ces parties comptent ensuite (bilans, sorties de théorie, statistiques…).
     * Le choix est mémorisé ; les mois plus anciens déjà stockés sont gardés mais ignorés.
     *
     * @param limit nombre de dernières parties (au moins 1), ou {@code null} pour tout l'historique
     */
    public synchronized ImportReport importGames(Username player, Integer limit) {
        Objects.requireNonNull(player, "player");
        if (limit != null && limit < 1) throw new IllegalArgumentException("limit must be >= 1, got " + limit);
        List<YearMonth> available = new ArrayList<>(source.months(player));
        Collections.sort(available);
        SortedSet<YearMonth> stored = store.months(player);
        YearMonth lastStored = stored.isEmpty() ? null : stored.last();

        int downloaded = 0;
        int covered = 0;
        for (int i = available.size() - 1; i >= 0; i--) {
            if (limit != null && covered >= limit) break;
            YearMonth month = available.get(i);
            boolean refresh = lastStored != null && !month.isBefore(lastStored);
            String pgn;
            if (!stored.contains(month) || refresh) {
                pgn = source.monthPgn(player, month);
                store.save(player, month, pgn);
                downloaded++;
            } else if (limit != null) {
                pgn = store.read(player, month);     // déjà là : on le relit seulement pour compter
            } else {
                continue;
            }
            if (limit != null) covered += usableGames(pgn, player);
        }
        store.saveImportLimit(player, limit);
        cache.remove(player);
        PlayerGames games = games(player);
        return new ImportReport(available.size(), downloaded, games.games().size(), games.skipped(), limit);
    }

    /** Choix « N dernières parties » du dernier import ({@code null} = tout l'historique). */
    public Integer importLimit(Username player) {
        OptionalInt limit = store.importLimit(Objects.requireNonNull(player, "player"));
        return limit.isPresent() ? limit.getAsInt() : null;
    }

    private int usableGames(String monthPgn, Username player) {
        int count = 0;
        for (PgnGame pgn : PgnSplitter.split(monthPgn)) {
            if (toImportedGame(pgn, player).isPresent()) count++;
        }
        return count;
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
        // games() est chronologique (date + heure, voir chronological) : on part de la fin pour qu'à date égale
        // (plusieurs parties le même jour), la plus récente passe d'abord — le tri est stable.
        List<ImportedGame> newestFirst = new ArrayList<>(games(player).games());
        Collections.reverse(newestFirst);       // List.reversed() n'existe pas sur les vieux Android (appli)
        return newestFirst.stream()
                .filter(g -> timeClass == null || g.timeClass() == timeClass)
                .filter(g -> family == null || g.openingFamily().equals(family))
                .filter(g -> color == null || g.color() == color)
                .sorted(Comparator.comparing(ImportedGame::date, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    /**
     * Lit les mois stockés du plus récent au plus ancien, en s'arrêtant à la limite d'import
     * (les {@code skipped} ne comptent que les mois parcourus), puis remet le tout dans l'ordre chronologique.
     */
    private PlayerGames load(Username player) {
        OptionalInt importLimit = store.importLimit(player);
        int limit = importLimit.isPresent() ? importLimit.getAsInt() : Integer.MAX_VALUE;
        List<YearMonth> months = new ArrayList<>(store.months(player));
        Collections.reverse(months);
        List<ImportedGame> newestFirst = new ArrayList<>();
        int skipped = 0;
        for (YearMonth month : months) {
            if (newestFirst.size() >= limit) break;
            List<PgnGame> monthGames = chronological(PgnSplitter.split(store.read(player, month)));
            for (int g = monthGames.size() - 1; g >= 0 && newestFirst.size() < limit; g--) {
                Optional<ImportedGame> game = toImportedGame(monthGames.get(g), player);
                if (game.isPresent()) newestFirst.add(game.get());
                else skipped++;
            }
        }
        Collections.reverse(newestFirst);
        return new PlayerGames(newestFirst, skipped);
    }

    /**
     * Chess.com range les parties d'un mois de la plus récente à la plus ancienne ; on ne se fie pas à
     * l'ordre du fichier et on trie par date et heure UTC (tri stable : sans en-têtes, l'ordre est gardé).
     */
    static List<PgnGame> chronological(List<PgnGame> games) {
        return games.stream().sorted(Comparator.comparing(GameLibrary::startKey,
                Comparator.nullsFirst(Comparator.naturalOrder()))).toList();
    }

    /** "2026.11.10 12:15:49" : se compare comme du texte (null si la date manque ou est invalide). */
    private static String startKey(PgnGame pgn) {
        String date = pgn.header("UTCDate") != null ? pgn.header("UTCDate") : pgn.header("Date");
        if (parseDate(date) == null) return null;
        String time = pgn.header("UTCTime");
        return date.trim() + " " + (time == null ? "" : time.trim());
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
