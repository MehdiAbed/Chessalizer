package fr.mehdi.chessalizer.android;

import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.GameSource;
import fr.mehdi.chessalizer.domain.port.GameSourceUnavailableException;
import fr.mehdi.chessalizer.domain.port.PlayerNotFoundException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adaptateur Chess.com pour Android (java.net.http n'existe pas sur Android) : même API publique que
 * {@code ChessComClient} côté serveur, avec HttpURLConnection. Une requête retentée sur 429 / 5xx.
 */
final class ChessComHttpSource implements GameSource {

    static final String BASE_URL = "https://api.chess.com/pub";
    private static final Pattern ARCHIVE_URL = Pattern.compile("/games/(\\d{4})/(\\d{2})\"");
    private static final int MAX_ATTEMPTS = 3;

    private final String baseUrl;

    ChessComHttpSource() {
        this(BASE_URL);
    }

    ChessComHttpSource(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    @Override
    public List<YearMonth> months(Username player) {
        Objects.requireNonNull(player, "player");
        Response r = get("/player/" + player.value() + "/games/archives");
        if (r.status == 404) throw new PlayerNotFoundException(player);
        ensureOk(r);
        return parseArchives(r.body);
    }

    @Override
    public String monthPgn(Username player, YearMonth month) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(month, "month");
        Response r = get(String.format(Locale.ROOT, "/player/%s/games/%04d/%02d/pgn",
                player.value(), month.getYear(), month.getMonthValue()));
        if (r.status == 404) return "";
        ensureOk(r);
        return r.body;
    }

    /** Mois des URL d'archives, triés et sans doublon ; tolère un JSON vide. */
    static List<YearMonth> parseArchives(String json) {
        TreeSet<YearMonth> months = new TreeSet<>();
        if (json != null) {
            Matcher m = ARCHIVE_URL.matcher(json);
            while (m.find()) {
                int month = Integer.parseInt(m.group(2));
                if (month >= 1 && month <= 12) months.add(YearMonth.of(Integer.parseInt(m.group(1)), month));
            }
        }
        return new ArrayList<>(months);
    }

    private record Response(int status, String body) {
    }

    private Response get(String path) {
        long delay = 1000;
        for (int attempt = 1; ; attempt++) {
            try {
                Response r = request(path);
                boolean retryable = r.status == 429 || r.status >= 500;
                if (!retryable || attempt >= MAX_ATTEMPTS) return r;
            } catch (IOException e) {
                if (attempt >= MAX_ATTEMPTS) {
                    throw new GameSourceUnavailableException("Chess.com injoignable (connexion Internet ?) : " + e.getMessage(), e);
                }
            }
            sleep(delay);
            delay *= 2;
        }
    }

    private Response request(String path) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(baseUrl + path).openConnection();
        try {
            c.setConnectTimeout(15_000);
            c.setReadTimeout(30_000);
            c.setRequestProperty("User-Agent", "chessalizer-android");
            int status = c.getResponseCode();
            InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
            return new Response(status, in == null ? "" : read(in));
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        try (in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static void ensureOk(Response r) {
        if (r.status == 429) throw new GameSourceUnavailableException("Chess.com limite les requêtes (429), réessaie dans une minute");
        if (r.status < 200 || r.status >= 300) throw new GameSourceUnavailableException("Réponse inattendue de Chess.com : HTTP " + r.status);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GameSourceUnavailableException("Requête Chess.com interrompue", e);
        }
    }
}
