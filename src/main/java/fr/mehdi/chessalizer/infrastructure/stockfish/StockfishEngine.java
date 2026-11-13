package fr.mehdi.chessalizer.infrastructure.stockfish;

import fr.mehdi.chessalizer.domain.model.EngineResult;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Pilote un processus Stockfish via le protocole UCI.
 * Le processus est démarré au premier appel et réutilisé ensuite ;
 * les appels sont sérialisés car le moteur ne traite qu'une recherche à la fois.
 */
@Component
public class StockfishEngine implements ChessEngine, AutoCloseable {

    private final StockfishProperties properties;
    private Process process;
    private BufferedReader in;
    private BufferedWriter out;

    public StockfishEngine(StockfishProperties properties) {
        this.properties = properties;
    }

    @Override
    public EngineScore evaluate(String fen) {
        return analyse(fen).score();
    }

    /** Une seule recherche donne le score (dernière ligne « info … score ») et le meilleur coup (« bestmove »). */
    @Override
    public synchronized EngineResult analyse(String fen) {
        if (fen == null || fen.isBlank()) throw new IllegalArgumentException("fen must not be blank");
        try {
            ensureStarted();
            send("position fen " + fen);
            send("go depth " + properties.depth());
            EngineScore last = null;
            String line;
            while ((line = in.readLine()) != null) {
                var score = UciParser.parseScore(line);
                if (score.isPresent()) last = score.get();
                if (UciParser.isBestMove(line)) break;
            }
            if (line == null) {
                stop();
                throw new EngineException("Stockfish s'est arrêté pendant l'analyse");
            }
            if (last == null) throw new EngineException("Aucun score renvoyé par Stockfish pour " + fen);
            return new EngineResult(last, UciParser.parseBestMove(line).orElse(null));
        } catch (IOException e) {
            stop();
            throw new UncheckedIOException("Erreur de communication avec Stockfish", e);
        }
    }

    private void ensureStarted() throws IOException {
        if (process != null && process.isAlive()) return;
        try {
            process = new ProcessBuilder(properties.path()).redirectErrorStream(true).start();
        } catch (IOException e) {
            throw new EngineException("Impossible de lancer Stockfish (" + properties.path()
                    + "). Configure chessalizer.stockfish.path", e);
        }
        in = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        out = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        send("uci");
        waitFor("uciok");
        send("setoption name Threads value " + properties.threads());
        send("setoption name Hash value " + properties.hashMb());
        send("ucinewgame");
        send("isready");
        waitFor("readyok");
    }

    private void send(String command) throws IOException {
        out.write(command);
        out.newLine();
        out.flush();
    }

    private void waitFor(String expected) throws IOException {
        String line;
        while ((line = in.readLine()) != null) {
            if (line.trim().equals(expected)) return;
        }
        stop();
        throw new EngineException("Stockfish n'a pas répondu '" + expected + "'");
    }

    private void stop() {
        if (process == null) return;
        try {
            if (process.isAlive()) send("quit");
        } catch (IOException ignored) {
            // le processus est déjà mort
        }
        process.destroy();
        process = null;
    }

    @Override
    @PreDestroy
    public synchronized void close() {
        stop();
    }
}
