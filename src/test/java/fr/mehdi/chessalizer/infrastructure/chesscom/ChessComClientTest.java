package fr.mehdi.chessalizer.infrastructure.chesscom;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.PlayerNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests contre un faux serveur Chess.com local : aucun appel Internet. */
class ChessComClientTest {

    record Reply(int status, String body) {}

    private HttpServer server;
    private final Map<String, List<Reply>> replies = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> calls = new ConcurrentHashMap<>();
    private final List<String> userAgents = new CopyOnWriteArrayList<>();
    private ChessComClient client;

    private final Username hikaru = Username.of("Hikaru");

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
        client = clientWith(3);
    }

    private ChessComClient clientWith(int maxAttempts) {
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/pub/";
        return new ChessComClient(new ChessComProperties(base, "chessalizer-test", maxAttempts, 1, 5));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    /** Les réponses d'un chemin sont rendues dans l'ordre ; la dernière est répétée. */
    private void reply(String path, Reply... sequence) {
        replies.put(path, List.of(sequence));
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        userAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
        int n = calls.computeIfAbsent(path, p -> new AtomicInteger()).getAndIncrement();
        List<Reply> sequence = replies.getOrDefault(path, List.of(new Reply(404, "{}")));
        Reply r = sequence.get(Math.min(n, sequence.size() - 1));
        byte[] body = r.body().getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(r.status(), body.length == 0 ? -1 : body.length);
        if (body.length > 0) exchange.getResponseBody().write(body);
        exchange.close();
    }

    private int callsTo(String path) {
        return calls.getOrDefault(path, new AtomicInteger()).get();
    }

    static final String ARCHIVES = """
            {"archives":["https://api.chess.com/pub/player/hikaru/games/2024/02",
            "https://api.chess.com/pub/player/hikaru/games/2023/12",
            "https://api.chess.com/pub/player/hikaru/games/2024/01"]}""";

    @Test
    void monthsAreParsedSortedAndUsernameIsLowercased() {
        reply("/pub/player/hikaru/games/archives", new Reply(200, ARCHIVES));
        assertEquals(List.of(YearMonth.of(2023, 12), YearMonth.of(2024, 1), YearMonth.of(2024, 2)),
                client.months(hikaru));
        assertEquals(List.of("chessalizer-test"), userAgents);
    }

    @Test
    void unknownPlayer() {
        assertThrows(PlayerNotFoundException.class, () -> client.months(Username.of("nobody-here")));
    }

    @Test
    void playerWithoutGames() {
        reply("/pub/player/hikaru/games/archives", new Reply(200, "{\"archives\":[]}"));
        assertTrue(client.months(hikaru).isEmpty());
    }

    @Test
    void monthPgnIsDownloaded() {
        reply("/pub/player/hikaru/games/2024/01/pgn", new Reply(200, "[White \"Hikaru\"]\n\n1. e4 ♞ *"));
        assertEquals("[White \"Hikaru\"]\n\n1. e4 ♞ *", client.monthPgn(hikaru, YearMonth.of(2024, 1)));
    }

    @Test
    void missingMonthIsEmpty() {
        assertEquals("", client.monthPgn(hikaru, YearMonth.of(2010, 5)));
    }

    @Test
    void rateLimitIsRetried() {
        reply("/pub/player/hikaru/games/archives",
                new Reply(429, ""), new Reply(429, ""), new Reply(200, ARCHIVES));
        assertEquals(3, client.months(hikaru).size());
        assertEquals(3, callsTo("/pub/player/hikaru/games/archives"));
    }

    @Test
    void serverErrorIsRetriedThenSucceeds() {
        reply("/pub/player/hikaru/games/2024/01/pgn", new Reply(503, ""), new Reply(200, "ok"));
        assertEquals("ok", client.monthPgn(hikaru, YearMonth.of(2024, 1)));
    }

    @Test
    void persistentRateLimitFailsAfterMaxAttempts() {
        reply("/pub/player/hikaru/games/archives", new Reply(429, ""));
        var e = assertThrows(ChessComException.class, () -> client.months(hikaru));
        assertTrue(e.getMessage().contains("429"));
        assertEquals(3, callsTo("/pub/player/hikaru/games/archives"));
    }

    @Test
    void singleAttemptDoesNotRetry() {
        reply("/pub/player/hikaru/games/archives", new Reply(500, ""));
        assertThrows(ChessComException.class, () -> clientWith(1).months(hikaru));
        assertEquals(1, callsTo("/pub/player/hikaru/games/archives"));
    }

    @Test
    void clientErrorIsNotRetried() {
        reply("/pub/player/hikaru/games/2024/01/pgn", new Reply(403, ""));
        assertThrows(ChessComException.class, () -> client.monthPgn(hikaru, YearMonth.of(2024, 1)));
        assertEquals(1, callsTo("/pub/player/hikaru/games/2024/01/pgn"));
    }

    @Test
    void unreachableServer() {
        server.stop(0);
        var c = new ChessComClient(new ChessComProperties("http://127.0.0.1:1/pub", "t", 2, 1, 2));
        assertThrows(ChessComException.class, () -> c.months(hikaru));
    }

    @Test
    void parseArchivesEdgeCases() {
        assertTrue(ChessComClient.parseArchives(null).isEmpty());
        assertTrue(ChessComClient.parseArchives("").isEmpty());
        assertTrue(ChessComClient.parseArchives("not json").isEmpty());
        assertEquals(List.of(YearMonth.of(2024, 1)), ChessComClient.parseArchives(
                "[\"x/games/2024/01\",\"x/games/2024/01\",\"x/games/2024/13\",\"x/games/2024/00\"]"));
    }

    @Test
    void nullsAreRejected() {
        assertThrows(NullPointerException.class, () -> client.months(null));
        assertThrows(NullPointerException.class, () -> client.monthPgn(null, YearMonth.of(2024, 1)));
        assertThrows(NullPointerException.class, () -> client.monthPgn(hikaru, null));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void blankPropertiesAreRejected(String value) {
        assertThrows(IllegalArgumentException.class, () -> new ChessComProperties(value, "ua", 3, 0, 5));
        assertThrows(IllegalArgumentException.class, () -> new ChessComProperties("http://x", value, 3, 0, 5));
    }

    @Test
    void numericPropertiesBounds() {
        assertThrows(IllegalArgumentException.class, () -> new ChessComProperties("http://x", "ua", 0, 0, 5));
        assertThrows(IllegalArgumentException.class, () -> new ChessComProperties("http://x", "ua", 1, -1, 5));
        assertThrows(IllegalArgumentException.class, () -> new ChessComProperties("http://x", "ua", 1, 0, 0));
        assertEquals("http://x/pub", new ChessComProperties("http://x/pub/", "ua", 1, 0, 1).baseUrl());
    }
}
