package fr.mehdi.chessalizer.infrastructure.storage;

import fr.mehdi.chessalizer.domain.model.Username;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileGameStoreTest {

    @TempDir
    Path dir;

    private final Username alice = Username.of("Alice");

    @Test
    void emptyStoreHasNoMonths() {
        var store = new FileGameStore(dir);
        assertTrue(store.months(alice).isEmpty());
        assertEquals("", store.read(alice, YearMonth.of(2024, 1)));
    }

    @Test
    void saveThenReadAndListSorted() throws Exception {
        var store = new FileGameStore(dir);
        store.save(alice, YearMonth.of(2024, 3), "c");
        store.save(alice, YearMonth.of(2023, 12), "a");
        store.save(alice, YearMonth.of(2024, 1), "b");

        assertEquals(List.of(YearMonth.of(2023, 12), YearMonth.of(2024, 1), YearMonth.of(2024, 3)),
                List.copyOf(store.months(alice)));
        assertEquals("b", store.read(alice, YearMonth.of(2024, 1)));
        assertTrue(Files.isRegularFile(dir.resolve("alice").resolve("2024-01.pgn")));
    }

    @Test
    void saveReplacesAndLeavesNoTempFile() throws Exception {
        var store = new FileGameStore(dir);
        store.save(alice, YearMonth.of(2024, 1), "old");
        store.save(alice, YearMonth.of(2024, 1), "new é ♞");
        assertEquals("new é ♞", store.read(alice, YearMonth.of(2024, 1)));
        try (var files = Files.list(dir.resolve("alice"))) {
            assertEquals(List.of("2024-01.pgn"), files.map(p -> p.getFileName().toString()).toList());
        }
    }

    @Test
    void playersAreSeparatedAndCaseInsensitive() {
        var store = new FileGameStore(dir);
        store.save(alice, YearMonth.of(2024, 1), "alice");
        store.save(Username.of("bob"), YearMonth.of(2024, 2), "bob");
        assertEquals(1, store.months(Username.of("ALICE")).size());
        assertEquals("alice", store.read(Username.of("ALICE"), YearMonth.of(2024, 1)));
        assertFalse(store.months(alice).contains(YearMonth.of(2024, 2)));
    }

    @Test
    void foreignFilesAreIgnored() throws Exception {
        var store = new FileGameStore(dir);
        store.save(alice, YearMonth.of(2024, 1), "x");
        Files.writeString(dir.resolve("alice").resolve("notes.txt"), "x");
        Files.writeString(dir.resolve("alice").resolve("garbage.pgn"), "x");
        Files.writeString(dir.resolve("alice").resolve("2024-13.pgn"), "x");
        assertEquals(List.of(YearMonth.of(2024, 1)), List.copyOf(store.months(alice)));
    }

    @Test
    void emptyPgnIsStored() {
        var store = new FileGameStore(dir);
        store.save(alice, YearMonth.of(2024, 1), "");
        assertTrue(store.months(alice).contains(YearMonth.of(2024, 1)));
        assertEquals("", store.read(alice, YearMonth.of(2024, 1)));
    }

    @Test
    void propertiesConstructorUsesConfiguredDir() {
        var store = new FileGameStore(new GameStorageProperties(dir.toString()));
        store.save(alice, YearMonth.of(2024, 1), "x");
        assertTrue(Files.exists(dir.resolve("alice/2024-01.pgn")));
    }

    @Test
    void nullsAreRejected() {
        var store = new FileGameStore(dir);
        assertThrows(NullPointerException.class, () -> store.months(null));
        assertThrows(NullPointerException.class, () -> store.save(alice, null, "x"));
        assertThrows(NullPointerException.class, () -> store.save(alice, YearMonth.of(2024, 1), null));
        assertThrows(NullPointerException.class, () -> store.read(alice, null));
        assertThrows(IllegalArgumentException.class, () -> new GameStorageProperties(" "));
        assertThrows(IllegalArgumentException.class, () -> new GameStorageProperties(null));
    }

    @Test
    void importLimitIsAbsentByDefault() {
        assertTrue(new FileGameStore(dir).importLimit(alice).isEmpty());
    }

    @Test
    void importLimitRoundTripAndIsNotAMonth() {
        var store = new FileGameStore(dir);
        store.saveImportLimit(alice, 200);
        assertEquals(OptionalInt.of(200), store.importLimit(alice));
        assertEquals(OptionalInt.of(200), store.importLimit(Username.of("ALICE")));
        assertTrue(store.months(alice).isEmpty());
        assertTrue(store.importLimit(Username.of("bob")).isEmpty());

        store.saveImportLimit(alice, 50);
        assertEquals(OptionalInt.of(50), store.importLimit(alice));
    }

    @Test
    void nullLimitMeansWholeHistoryAndRemovesTheFile() {
        var store = new FileGameStore(dir);
        store.saveImportLimit(alice, 100);
        store.saveImportLimit(alice, null);
        assertTrue(store.importLimit(alice).isEmpty());
        assertFalse(Files.exists(dir.resolve("alice").resolve("import-limit.txt")));
        store.saveImportLimit(Username.of("bob"), null);       // rien à supprimer : pas d'erreur
    }

    @Test
    void corruptedOrNonPositiveLimitFileMeansWholeHistory() throws Exception {
        var store = new FileGameStore(dir);
        Files.createDirectories(dir.resolve("alice"));
        Files.writeString(dir.resolve("alice").resolve("import-limit.txt"), "beaucoup");
        assertTrue(store.importLimit(alice).isEmpty());
        Files.writeString(dir.resolve("alice").resolve("import-limit.txt"), "0");
        assertTrue(store.importLimit(alice).isEmpty());
        Files.writeString(dir.resolve("alice").resolve("import-limit.txt"), " 75\n");
        assertEquals(OptionalInt.of(75), store.importLimit(alice));
    }
}
