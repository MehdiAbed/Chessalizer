package fr.mehdi.chessalizer.infrastructure.chesscom;

import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.GameSource;
import fr.mehdi.chessalizer.domain.port.PlayerNotFoundException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Client de l'API publique Chess.com (lecture seule, sans authentification).
 * <ul>
 *   <li>{@code /player/{pseudo}/games/archives} : liste des mois joués ;</li>
 *   <li>{@code /player/{pseudo}/games/{AAAA}/{MM}/pgn} : toutes les parties du mois en PGN.</li>
 * </ul>
 * Les requêtes sont envoyées une par une ; en cas de limitation (429) ou d'erreur serveur (5xx),
 * la requête est retentée après une attente croissante.
 */
@Component
public class ChessComClient implements GameSource {

    private static final Pattern ARCHIVE_URL = Pattern.compile("/games/(\\d{4})/(\\d{2})\"");

    private final ChessComProperties properties;
    private final HttpClient http;

    public ChessComClient(ChessComProperties properties) {
        this.properties = properties;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(properties.timeoutSeconds()))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public List<YearMonth> months(Username player) {
        Objects.requireNonNull(player, "player");
        HttpResponse<String> response = get("/player/" + player.value() + "/games/archives");
        if (response.statusCode() == 404) throw new PlayerNotFoundException(player);
        ensureOk(response);
        return parseArchives(response.body());
    }

    @Override
    public String monthPgn(Username player, YearMonth month) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(month, "month");
        String path = "/player/%s/games/%04d/%02d/pgn".formatted(player.value(), month.getYear(), month.getMonthValue());
        HttpResponse<String> response = get(path);
        if (response.statusCode() == 404) return "";
        ensureOk(response);
        return response.body();
    }

    /** Extrait les mois des URL d'archives ; tolère un JSON vide ou sans archives. */
    static List<YearMonth> parseArchives(String json) {
        List<YearMonth> months = new ArrayList<>();
        if (json == null) return months;
        Matcher m = ARCHIVE_URL.matcher(json);
        while (m.find()) {
            int month = Integer.parseInt(m.group(2));
            if (month >= 1 && month <= 12) months.add(YearMonth.of(Integer.parseInt(m.group(1)), month));
        }
        return months.stream().distinct().sorted().toList();
    }

    private HttpResponse<String> get(String path) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.baseUrl() + path))
                .timeout(Duration.ofSeconds(properties.timeoutSeconds()))
                .header("User-Agent", properties.userAgent())
                .GET()
                .build();
        long delay = properties.retryDelayMs();
        for (int attempt = 1; ; attempt++) {
            HttpResponse<String> response;
            try {
                response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (IOException e) {
                if (attempt >= properties.maxAttempts()) {
                    throw new ChessComException("Chess.com injoignable : " + e.getMessage(), e);
                }
                sleep(delay);
                delay *= 2;
                continue;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ChessComException("Requête Chess.com interrompue", e);
            }
            boolean retryable = response.statusCode() == 429 || response.statusCode() >= 500;
            if (!retryable || attempt >= properties.maxAttempts()) return response;
            sleep(delay);
            delay *= 2;
        }
    }

    private static void ensureOk(HttpResponse<String> response) {
        int status = response.statusCode();
        if (status == 429) throw new ChessComException("Chess.com limite les requêtes (429), réessaie dans une minute");
        if (status < 200 || status >= 300) throw new ChessComException("Réponse inattendue de Chess.com : HTTP " + status);
    }

    private static void sleep(long millis) {
        if (millis <= 0) return;
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ChessComException("Requête Chess.com interrompue", e);
        }
    }
}
