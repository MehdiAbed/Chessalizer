package fr.mehdi.chessalizer.infrastructure.openings;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import fr.mehdi.chessalizer.domain.service.PgnParser;
import fr.mehdi.chessalizer.domain.model.Opening;
import fr.mehdi.chessalizer.domain.port.OpeningBook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Base d'ouvertures Lichess (CC0) embarquée dans {@code resources/openings/*.tsv}.
 * Chaque ligne est rejouée au démarrage : toutes les positions traversées sont « théoriques »,
 * et la position finale de chaque ligne porte le nom de l'ouverture.
 */
@Component
public class LichessOpeningBook implements OpeningBook {

    private static final Logger log = LoggerFactory.getLogger(LichessOpeningBook.class);
    static final List<String> DEFAULT_FILES =
            List.of("openings/a.tsv", "openings/b.tsv", "openings/c.tsv", "openings/d.tsv", "openings/e.tsv");

    private final Set<String> positions = new HashSet<>();
    private final Map<String, Opening> names = new HashMap<>();
    private int maxPlies;

    public LichessOpeningBook() {
        this(DEFAULT_FILES);
    }

    LichessOpeningBook(List<String> classpathFiles) {
        for (String file : classpathFiles) load(file);
        log.info("Base d'ouvertures chargée : {} positions, {} ouvertures nommées", positions.size(), names.size());
    }

    @Override
    public boolean contains(String fen) {
        return positions.contains(key(fen));
    }

    @Override
    public Optional<Opening> name(String fen) {
        return Optional.ofNullable(names.get(key(fen)));
    }

    @Override
    public int maxPlies() {
        return maxPlies;
    }

    int size() {
        return positions.size();
    }

    /**
     * Clé de position : pièces, trait et droits de roque (3 premiers champs de la FEN).
     * Les compteurs de coups sont ignorés pour reconnaître les transpositions. La case
     * en passant aussi : chesslib l'écrit après chaque poussée de deux cases, même sans
     * prise possible, ce qui empêcherait de reconnaître 1. Nf3 d5 2. d4 = 1. d4 d5 2. Nf3.
     */
    static String key(String fen) {
        Objects.requireNonNull(fen, "fen");
        String[] fields = fen.trim().split("\\s+");
        if (fields.length < 3) throw new IllegalArgumentException("invalid FEN: " + fen);
        return String.join(" ", fields[0], fields[1], fields[2]);
    }

    private void load(String file) {
        InputStream in = getClass().getClassLoader().getResourceAsStream(file);
        if (in == null) throw new IllegalStateException("Fichier d'ouvertures introuvable : " + file);
        try (var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (lineNumber == 1 && line.startsWith("eco\t")) continue; // en-tête
                if (line.isBlank()) continue;
                addLine(file, lineNumber, line);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture impossible : " + file, e);
        }
    }

    private void addLine(String file, int lineNumber, String line) {
        String[] columns = line.split("\t");
        if (columns.length < 3) {
            log.warn("{}:{} ignorée (colonnes manquantes)", file, lineNumber);
            return;
        }
        try {
            Opening opening = new Opening(columns[0].trim(), columns[1].trim());
            MoveList moves = new MoveList();
            moves.loadFromSan(String.join(" ", PgnParser.extractSanMoves(columns[2])));

            Board board = new Board();
            for (Move move : moves) {
                board.doMove(move);
                positions.add(key(board.getFen()));
            }
            // En cas de doublon (transposition), le premier nom rencontré est conservé
            names.putIfAbsent(key(board.getFen()), opening);
            maxPlies = Math.max(maxPlies, moves.size());
        } catch (RuntimeException e) {
            log.warn("{}:{} ignorée : {}", file, lineNumber, e.getMessage());
        }
    }
}
