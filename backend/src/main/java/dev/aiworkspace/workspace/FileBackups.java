package dev.aiworkspace.workspace;

import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.DataCipher;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Versões anteriores dos arquivos que o aplicativo gravou, na pasta de dados do aplicativo. */
@Component
public class FileBackups {

    static final int KEEP = 20;

    private final JdbcClient jdbc;
    private final DataCipher cipher;
    private final Path folder;

    FileBackups(JdbcClient jdbc, DataCipher cipher, @Value("${app.data-dir}") Path dataDirectory) {
        this.jdbc = jdbc;
        this.cipher = cipher;
        this.folder = dataDirectory.resolve("backups");
    }

    public record Backup(String id, long size, Instant createdAt) {}

    public void save(Path file, byte[] content) {
        var id = UUID.randomUUID().toString();
        try {
            Files.createDirectories(folder);
            Files.write(folder.resolve(id), cipher.encrypt(content), StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        jdbc.sql("INSERT INTO file_backup (id, path, size, created_at) VALUES (?, ?, ?, ?)")
                .params(id, file.toString(), content.length, Instant.now().toString())
                .update();
        list(file).stream().skip(KEEP).forEach(old -> delete(old.id()));
    }

    /** Do mais novo para o mais antigo. */
    public List<Backup> list(Path file) {
        return jdbc.sql(
                        "SELECT id, size, created_at FROM file_backup WHERE path = ?"
                                + " ORDER BY sequence DESC")
                .param(file.toString())
                .query((rs, rowNum) ->
                        new Backup(
                                rs.getString("id"),
                                rs.getLong("size"),
                                Instant.parse(rs.getString("created_at"))))
                .list();
    }

    /** O ID só vale para o arquivo a que pertence. */
    public byte[] read(Path file, String id) {
        var known = list(file).stream().filter(backup -> backup.id().equals(id)).findFirst();
        try {
            return cipher.decrypt(
                    Files.readAllBytes(
                            folder.resolve(known.orElseThrow(FileBackups::missing).id())));
        } catch (IOException | GeneralSecurityException e) {
            throw missing();
        }
    }

    private void delete(String id) {
        jdbc.sql("DELETE FROM file_backup WHERE id = ?").param(id).update();
        try {
            Files.deleteIfExists(folder.resolve(id));
        } catch (IOException ignored) {
            // Sem registro, o arquivo não aparece mais; ocupar espaço é o único efeito.
        }
    }

    private static ApiException missing() {
        return ApiException.notFound("Esta versão não está mais disponível.");
    }
}
