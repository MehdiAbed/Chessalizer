package fr.mehdi.chessalizer.application;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.GameFacts;
import fr.mehdi.chessalizer.domain.model.GameOutcome;
import fr.mehdi.chessalizer.domain.model.ImportedGame;
import fr.mehdi.chessalizer.domain.model.Termination;
import fr.mehdi.chessalizer.domain.service.PgnParser;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extrait les {@link GameFacts} des parties importées, à partir des en-têtes et des commentaires
 * d'horloge du PGN Chess.com, puis reconstitue les sessions de jeu.
 */
public final class GameFactsExtractor {

    /** Deux parties séparées de moins de 30 minutes appartiennent à la même session. */
    public static final Duration SESSION_GAP = Duration.ofMinutes(30);

    private static final DateTimeFormatter PGN_DATE =
            DateTimeFormatter.ofPattern("uuuu.MM.dd").withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern CLOCK = Pattern.compile("\\[%clk (\\d+):(\\d{1,2}):(\\d{1,2}(?:\\.\\d+)?)]");

    private GameFactsExtractor() {
    }

    /** Partie lue, avant le calcul des sessions. */
    record Parsed(ImportedGame game, Instant start, Instant end, Integer baseSeconds, Integer playerElo,
                  Integer opponentElo, Termination termination, int plies, Double clockLeftRatio) {
    }

    /**
     * Faits de toutes les parties, dans l'ordre chronologique, avec rang dans la session et séries.
     * Les parties sans date ni heure UTC sont ignorées.
     */
    public static List<GameFacts> extract(List<ImportedGame> games, ZoneId zone) {
        Objects.requireNonNull(games, "games");
        Objects.requireNonNull(zone, "zone");
        List<Parsed> parsed = new ArrayList<>();
        for (ImportedGame game : games) parse(game).ifPresent(parsed::add);
        parsed.sort(Comparator.comparing(Parsed::start));

        List<GameFacts> facts = new ArrayList<>();
        Parsed previous = null;
        int sessionIndex = 0;
        int lossStreak = 0;
        for (Parsed p : parsed) {
            boolean sameSession = previous != null
                    && !p.start().isAfter((previous.end() != null ? previous.end() : previous.start()).plus(SESSION_GAP));
            GameOutcome previousOutcome = null;
            if (sameSession) {
                sessionIndex++;
                previousOutcome = previous.game().outcome();
                lossStreak = previousOutcome == GameOutcome.LOSS ? lossStreak + 1 : 0;
            } else {
                sessionIndex = 1;
                lossStreak = 0;
            }
            ImportedGame g = p.game();
            facts.add(new GameFacts(LocalDateTime.ofInstant(p.start(), zone), g.color(), g.outcome(), g.timeClass(),
                    p.baseSeconds(), p.playerElo(), p.opponentElo(), p.termination(), p.plies(), g.openingFamily(),
                    g.bookPlies(), p.clockLeftRatio(), sessionIndex, previousOutcome, lossStreak));
            previous = p;
        }
        return facts;
    }

    static Optional<Parsed> parse(ImportedGame game) {
        List<PgnGame> split = PgnSplitter.split(game.pgn());
        if (split.isEmpty()) return Optional.empty();
        PgnGame pgn = split.getFirst();
        Instant start = instant(pgn.header("UTCDate"), pgn.header("UTCTime"));
        if (start == null) return Optional.empty();
        Instant end = instant(pgn.header("EndDate"), pgn.header("EndTime"));
        if (end != null && end.isBefore(start)) end = null;

        boolean white = game.color() == Color.WHITE;
        Integer playerElo = integer(pgn.header(white ? "WhiteElo" : "BlackElo"));
        Integer opponentElo = integer(pgn.header(white ? "BlackElo" : "WhiteElo"));
        Integer base = baseSeconds(pgn.header("TimeControl"));

        int plies;
        try {
            plies = PgnParser.extractSanMoves(pgn.movetext()).size();
        } catch (IllegalArgumentException e) {
            plies = 0;
        }
        Double clockLeft = null;
        Integer lastClock = lastClock(pgn.movetext(), game.color());
        if (lastClock != null && base != null && base > 0) clockLeft = Math.min(1.0, lastClock / (double) base);

        return Optional.of(new Parsed(game, start, end, base, playerElo, opponentElo,
                termination(pgn.header("Termination")), plies, clockLeft));
    }

    /** Termination Chess.com : « X won by resignation », « Game drawn by repetition »… */
    static Termination termination(String text) {
        if (text == null) return Termination.OTHER;
        String t = text.toLowerCase(Locale.ROOT);
        if (t.contains("timeout vs insufficient")) return Termination.TIMEOUT_VS_INSUFFICIENT_MATERIAL;
        if (t.contains("checkmate")) return Termination.CHECKMATE;
        if (t.contains("resignation")) return Termination.RESIGNATION;
        if (t.contains("on time")) return Termination.TIMEOUT;
        if (t.contains("abandoned")) return Termination.ABANDONED;
        if (t.contains("agreement")) return Termination.AGREEMENT;
        if (t.contains("repetition")) return Termination.REPETITION;
        if (t.contains("stalemate")) return Termination.STALEMATE;
        if (t.contains("insufficient material")) return Termination.INSUFFICIENT_MATERIAL;
        if (t.contains("50-move")) return Termination.FIFTY_MOVES;
        return Termination.OTHER;
    }

    /** "180+2" → 180 ; "600" → 600 ; parties « daily » ("1/86400") ou inconnues → null. */
    static Integer baseSeconds(String timeControl) {
        if (timeControl == null || timeControl.contains("/")) return null;
        String base = timeControl.trim().split("\\+")[0];
        return integer(base);
    }

    /** Dernière horloge du joueur (en secondes) : les commentaires [%clk] alternent Blancs, Noirs. */
    static Integer lastClock(String movetext, Color color) {
        if (movetext == null) return null;
        Matcher m = CLOCK.matcher(movetext);
        Integer last = null;
        int index = 0;
        while (m.find()) {
            boolean whiteClock = index % 2 == 0;
            if (whiteClock == (color == Color.WHITE)) {
                double seconds = Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60
                        + Double.parseDouble(m.group(3));
                last = (int) Math.round(seconds);
            }
            index++;
        }
        return last;
    }

    private static Instant instant(String date, String time) {
        if (date == null || time == null) return null;
        try {
            return LocalDateTime.of(LocalDate.parse(date.trim(), PGN_DATE), LocalTime.parse(time.trim()))
                    .toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static Integer integer(String value) {
        if (value == null) return null;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
