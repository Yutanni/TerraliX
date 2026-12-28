package br.com.terralix.storage.backup;

import br.com.terralix.storage.Database;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Cria backups com data no nome e apaga os antigos. */
public final class BackupService {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS");

    /** Só estes entram na limpeza; as cópias feitas antes de migrações ficam. */
    private static final Pattern OWN_FILE =
            Pattern.compile("backup-\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2}-\\d{3}\\.db");

    private final Database database;
    private final Path folder;

    public BackupService(Database database, Path folder) {
        this.database = database;
        this.folder = folder;
    }

    /** Cria um backup e mantém só os {@code keep} mais recentes, contando com ele. */
    public CompletableFuture<Path> create(int keep) {
        Path target = folder.resolve("backup-" + LocalDateTime.now().format(STAMP) + ".db");
        return database.backup(target).thenApply(created -> {
            prune(keep);
            return created;
        });
    }

    private void prune(int keep) {
        try (Stream<Path> files = Files.list(folder)) {
            List<Path> newestFirst = files
                    .filter(file -> OWN_FILE.matcher(file.getFileName().toString()).matches())
                    .sorted((a, b) -> b.getFileName().compareTo(a.getFileName()))
                    .toList();
            for (Path old : newestFirst.subList(Math.min(keep, newestFirst.size()), newestFirst.size())) {
                Files.deleteIfExists(old);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("O backup foi criado, mas a limpeza dos antigos falhou", e);
        }
    }
}
