package fr.mehdi.chessalizer.android;

import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.GameSourceUnavailableException;
import fr.mehdi.chessalizer.domain.port.PlayerNotFoundException;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Adaptateur Chess.com Android, contre un faux serveur HTTP local (aucun appel Internet). */
public class ChessComHttpSourceTest {

    /** Faux serveur HTTP minimal (les tests Android n'ont pas com.sun.net.httpserver). */
    ServerSocket server;
    Thread loop;
    String base;
    final AtomicInteger calls = new AtomicInteger();
    final Map<String, int[]> routes = new ConcurrentHashMap<>();
    final Username me = Username.of("me_player");

    @Before
    public void start() throws IOException {
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        base = "http://127.0.0.1:" + server.getLocalPort() + "/pub";
        loop = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) {
                    serve(s);
                } catch (IOException e) {
                    // serveur fermé
                }
            }
        });
        loop.setDaemon(true);
        loop.start();
    }

    @After
    public void stop() throws IOException {
        server.close();
    }

    void serve(Socket s) throws IOException {
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        String path = in.readLine().split(" ")[1];
        String line;
        while ((line = in.readLine()) != null && !line.isEmpty()) {
            // en-têtes ignorés
        }
        int[] statuses = routes.get(path);
        int status = 404;
        if (statuses != null) status = statuses[Math.min(calls.getAndIncrement(), statuses.length - 1)];
        byte[] body = (status == 200 ? bodyFor(path) : "{\"code\":0}").getBytes(StandardCharsets.UTF_8);
        OutputStream out = s.getOutputStream();
        out.write(("HTTP/1.1 " + status + " X\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    void route(String path, int... statuses) {
        routes.put(path, statuses);
    }

    static String bodyFor(String path) {
        if (path.endsWith("/archives")) {
            return "{\"archives\":[\"https://api.chess.com/pub/player/me_player/games/2026/11\","
                    + "\"https://api.chess.com/pub/player/me_player/games/2025/02\","
                    + "\"https://api.chess.com/pub/player/me_player/games/2026/11\"]}";
        }
        return "[Event \"Live Chess\"]\n\n1. e4 *\n";
    }

    @Test
    public void monthsAreSortedWithoutDuplicates() {
        route("/pub/player/me_player/games/archives", 200);
        assertEquals(List.of(YearMonth.of(2025, 2), YearMonth.of(2026, 11)), new ChessComHttpSource(base).months(me));
    }

    @Test
    public void unknownPlayer() {
        route("/pub/player/me_player/games/archives", 404);
        assertThrows(PlayerNotFoundException.class, () -> new ChessComHttpSource(base).months(me));
    }

    @Test
    public void monthPgnAndMissingMonth() {
        route("/pub/player/me_player/games/2026/11/pgn", 200);
        assertTrue(new ChessComHttpSource(base).monthPgn(me, YearMonth.of(2026, 11)).contains("1. e4"));
        assertEquals("", new ChessComHttpSource(base).monthPgn(me, YearMonth.of(2026, 10)));   // pas de route : 404
    }

    @Test
    public void rateLimitIsRetried() {
        route("/pub/player/me_player/games/archives", 429, 200);
        assertEquals(2, new ChessComHttpSource(base).months(me).size());
        assertEquals(2, calls.get());
    }

    @Test
    public void persistentServerErrorGivesAClearMessage() {
        route("/pub/player/me_player/games/archives", 503);
        GameSourceUnavailableException e = assertThrows(GameSourceUnavailableException.class,
                () -> new ChessComHttpSource(base).months(me));
        assertTrue(e.getMessage().contains("503"));
        assertEquals(3, calls.get());
    }

    @Test
    public void unreachableServer() throws IOException {
        server.close();
        GameSourceUnavailableException e = assertThrows(GameSourceUnavailableException.class,
                () -> new ChessComHttpSource(base).months(me));
        assertTrue(e.getMessage().startsWith("Chess.com injoignable"));
    }

    @Test
    public void archiveParsingEdgeCases() {
        assertTrue(ChessComHttpSource.parseArchives(null).isEmpty());
        assertTrue(ChessComHttpSource.parseArchives("{}").isEmpty());
        assertTrue(ChessComHttpSource.parseArchives("[\"/games/2026/13\"]").isEmpty());
        assertEquals(List.of(YearMonth.of(2026, 1)), ChessComHttpSource.parseArchives("[\"/games/2026/01\"]"));
    }
}
