package fr.mehdi.chessalizer.infrastructure.storage;

import fr.mehdi.chessalizer.domain.port.EvaluationCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cache d'évaluations gardé en mémoire et recopié dans un fichier texte (une ligne
 * « position TAB centipions »), pour survivre aux redémarrages. Le fichier est relu au démarrage ;
 * les lignes abîmées sont ignorées.
 */
@Component
public class FileEvaluationCache implements EvaluationCache {

    private static final Logger log = LoggerFactory.getLogger(FileEvaluationCache.class);

    private final Path file;
    private final Map<String, Integer> values = new ConcurrentHashMap<>();

    @Autowired
    public FileEvaluationCache(@Value("${chessalizer.evaluations.file:data/evaluations.tsv}") String file) {
        this(Path.of(file));
    }

    FileEvaluationCache(Path file) {
        this.file = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        load();
    }

    @Override
    public OptionalInt get(String positionKey) {
        Integer v = values.get(Objects.requireNonNull(positionKey, "positionKey"));
        return v == null ? OptionalInt.empty() : OptionalInt.of(v);
    }

    @Override
    public synchronized void put(String positionKey, int centipawns) {
        Objects.requireNonNull(positionKey, "positionKey");
        if (positionKey.contains("\t") || positionKey.contains("\n")) {
            throw new IllegalArgumentException("invalid position key");
        }
        Integer previous = values.put(positionKey, centipawns);
        if (previous != null && previous == centipawns) return;
        try {
            Files.createDirectories(file.getParent());
            try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                out.write(positionKey + "\t" + centipawns);
                out.newLine();
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Écriture impossible : " + file, e);
        }
    }

    int size() {
        return values.size();
    }

    private void load() {
        if (!Files.isRegularFile(file)) return;
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.warn("Cache d'évaluations illisible ({}), il repart de zéro", file);
            return;
        }
        for (String line : lines) {
            int tab = line.lastIndexOf('\t');
            if (tab <= 0) continue;
            try {
                values.put(line.substring(0, tab), Integer.parseInt(line.substring(tab + 1).trim()));
            } catch (NumberFormatException ignored) {
                // ligne abîmée (ex. écriture interrompue) : ignorée
            }
        }
        log.info("Cache d'évaluations chargé : {} positions ({})", values.size(), file);
    }
}
