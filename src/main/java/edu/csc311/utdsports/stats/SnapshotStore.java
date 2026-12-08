package edu.csc311.utdsports.stats;

import edu.csc311.utdsports.common.Json;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/** Saves one small JSON file per partition. */
public class SnapshotStore {

    private final Path directory;

    public SnapshotStore(Path directory) {
        this.directory = directory;
    }

    /** In the user's home folder on purpose: cloud-sync tools such as OneDrive can lock files. */
    public static Path defaultDirectory() {
        String override = System.getProperty("stats.state.dir");
        return override != null
                ? Path.of(override)
                : Path.of(System.getProperty("user.home"), ".utdsports", "stats-state");
    }

    public Optional<Snapshot> load(int partition) {
        Path file = file(partition);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Json.MAPPER.readValue(file.toFile(), Snapshot.class));
        } catch (IOException e) {
            System.out.println("Unreadable snapshot " + file + ", rebuilding from Kafka instead");
            return Optional.empty();
        }
    }

    /**
     * Writes to a temporary file and then renames it over the old one. A crash in the middle leaves
     * either the old snapshot or the new one, never half of each.
     */
    public void save(int partition, Snapshot snapshot) {
        try {
            Files.createDirectories(directory);
            Path temporary = directory.resolve("partition-" + partition + ".tmp");
            Json.MAPPER.writeValue(temporary.toFile(), snapshot);
            Files.move(temporary, file(partition),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not save partition " + partition, e);
        }
    }

    private Path file(int partition) {
        return directory.resolve("partition-" + partition + ".json");
    }
}
