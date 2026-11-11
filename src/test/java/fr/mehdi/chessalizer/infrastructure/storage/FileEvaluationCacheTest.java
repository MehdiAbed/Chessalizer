package fr.mehdi.chessalizer.infrastructure.storage;

import fr.mehdi.chessalizer.domain.port.EvaluationCache;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileEvaluationCacheTest {

    @TempDir
    Path dir;

    static final String KEY = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -";

    @Test
    void missingFileGivesEmptyCache() {
        var cache = new FileEvaluationCache(dir.resolve("none/evals.tsv"));
        assertTrue(cache.get(KEY).isEmpty());
        assertEquals(0, cache.size());
    }

    @Test
    void valuesSurviveARestart() {
        Path file = dir.resolve("sub/evals.tsv");
        var cache = new FileEvaluationCache(file);
        cache.put(KEY, 34);
        cache.put("8/8/8/8/8/8/8/K6k b - -", -1000);

        var reloaded = new FileEvaluationCache(file);
        assertEquals(OptionalInt.of(34), reloaded.get(KEY));
        assertEquals(OptionalInt.of(-1000), reloaded.get("8/8/8/8/8/8/8/K6k b - -"));
        assertEquals(2, reloaded.size());
    }

    @Test
    void lastValueWinsAndSameValueIsNotRewritten() throws Exception {
        Path file = dir.resolve("evals.tsv");
        var cache = new FileEvaluationCache(file);
        cache.put(KEY, 10);
        cache.put(KEY, 10);
        cache.put(KEY, 20);
        assertEquals(2, Files.readAllLines(file).size());
        assertEquals(OptionalInt.of(20), new FileEvaluationCache(file).get(KEY));
    }

    @Test
    void damagedLinesAreIgnored() throws Exception {
        Path file = dir.resolve("evals.tsv");
        Files.writeString(file, KEY + "\t12\nno tab here\n\t5\nkey\tnot-a-number\nkey2\t-7\n" + KEY.substring(0, 10));
        var cache = new FileEvaluationCache(file);
        assertEquals(OptionalInt.of(12), cache.get(KEY));
        assertEquals(OptionalInt.of(-7), cache.get("key2"));
        assertEquals(2, cache.size());
    }

    @Test
    void invalidKeysAreRejected() {
        var cache = new FileEvaluationCache(dir.resolve("evals.tsv"));
        assertThrows(IllegalArgumentException.class, () -> cache.put("a\tb", 1));
        assertThrows(IllegalArgumentException.class, () -> cache.put("a\nb", 1));
        assertThrows(NullPointerException.class, () -> cache.put(null, 1));
        assertThrows(NullPointerException.class, () -> cache.get(null));
    }

    @Test
    void inMemoryCache() {
        var cache = new InMemoryEvaluationCache();
        assertTrue(cache.get(KEY).isEmpty());
        cache.put(KEY, 5);
        assertEquals(OptionalInt.of(5), cache.get(KEY));
        assertThrows(NullPointerException.class, () -> cache.get(null));
        assertThrows(NullPointerException.class, () -> cache.put(null, 1));
    }
}
