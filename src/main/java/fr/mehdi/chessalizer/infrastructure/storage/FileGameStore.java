package fr.mehdi.chessalizer.infrastructure.storage;

import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.GameStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Stocke les parties sur disque : {@code <dir>/<pseudo>/<AAAA-MM>.pgn}, plus {@code import-limit.txt}.
 * Le pseudo est validé par {@link Username}, ce qui empêche toute sortie du dossier.
 */
@Component
public class FileGameStore implements GameStore {

    private static final String EXTENSION = ".pgn";
    /** Choix « N dernières parties » du dernier import (absent = tout l'historique). */
    private static final String LIMIT_FILE = "import-limit.txt";

    private final Path root;

    @Autowired
    public FileGameStore(GameStorageProperties properties) {
        this(Path.of(properties.dir()));
    }

    FileGameStore(Path root) {
        this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
    }

    @Override
    public SortedSet<YearMonth> months(Username player) {
        Path dir = playerDir(player);
        SortedSet<YearMonth> months = new TreeSet<>();
        if (!Files.isDirectory(dir)) return months;
        try (Stream<Path> files = Files.list(dir)) {
            files.map(p -> p.getFileName().toString())
                    .filter(name -> name.endsWith(EXTENSION))
                    .forEach(name -> {
                        try {
                            months.add(YearMonth.parse(name.substring(0, name.length() - EXTENSION.length())));
                        } catch (DateTimeParseException ignored) {
                            // fichier étranger : ignoré
                        }
                    });
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture impossible : " + dir, e);
        }
        return months;
    }

    @Override
    public void save(Username player, YearMonth month, String pgn) {
        Objects.requireNonNull(pgn, "pgn");
        Path target = file(player, month);
        try {
            Files.createDirectories(target.getParent());
            // Écriture dans un fichier temporaire puis renommage : pas de fichier à moitié écrit
            Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
            Files.writeString(tmp, pgn, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Écriture impossible : " + target, e);
        }
    }

    @Override
    public String read(Username player, YearMonth month) {
        Path file = file(player, month);
        if (!Files.isRegularFile(file)) return "";
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture impossible : " + file, e);
        }
    }

    @Override
    public OptionalInt importLimit(Username player) {
        Path file = playerDir(player).resolve(LIMIT_FILE);
        if (!Files.isRegularFile(file)) return OptionalInt.empty();
        try {
            int limit = Integer.parseInt(Files.readString(file, StandardCharsets.UTF_8).trim());
            return limit > 0 ? OptionalInt.of(limit) : OptionalInt.empty();
        } catch (NumberFormatException e) {
            return OptionalInt.empty();          // fichier abîmé : tout l'historique
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture impossible : " + file, e);
        }
    }

    @Override
    public void saveImportLimit(Username player, Integer limit) {
        Path file = playerDir(player).resolve(LIMIT_FILE);
        try {
            if (limit == null) {
                Files.deleteIfExists(file);
            } else {
                Files.createDirectories(file.getParent());
                Files.writeString(file, limit.toString(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Écriture impossible : " + file, e);
        }
    }

    private Path playerDir(Username player) {
        Objects.requireNonNull(player, "player");
        return root.resolve(player.value());
    }

    private Path file(Username player, YearMonth month) {
        Objects.requireNonNull(month, "month");
        return playerDir(player).resolve(month + EXTENSION);
    }
}
