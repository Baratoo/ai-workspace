package dev.aiworkspace.resource;

import dev.aiworkspace.shared.ApiException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Grava uma cópia onde o usuário escolheu no diálogo nativo de salvar. */
@Component
public class ResourceExporter {

    private final ResourceReader reader;

    ResourceExporter(ResourceReader reader) {
        this.reader = reader;
    }

    /** Skill vira ZIP com a pasta dentro; subagent e rule, o próprio arquivo. */
    void export(ResourceRef ref, String destination) {
        var contents = reader.read(ref);
        if (!contents.complete()) {
            throw ApiException.rejected(
                    "INCOMPLETE", "A pasta contém links ou arquivos grandes demais para exportar.");
        }
        save(
                destination,
                ref.kind() == ResourceKind.SKILL
                        ? zip(ref.path(), contents)
                        : contents.files().getFirst().content());
    }

    public static void save(String destination, byte[] content) {
        try {
            var target = Path.of(destination);
            if (!target.isAbsolute() || destination.startsWith("\\\\")) {
                throw ApiException.accessDenied();
            }
            var temporary = target.resolveSibling(".aiw-" + UUID.randomUUID() + ".tmp");
            try {
                Files.write(temporary, content);
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException | InvalidPathException e) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "WRITE_FAILED",
                    "Não foi possível salvar o arquivo nesse local.");
        }
    }

    private static byte[] zip(String name, ResourceReader.Contents contents) {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (var file : contents.files()) {
                zip.putNextEntry(new ZipEntry(name + "/" + file.path()));
                zip.write(file.content());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }
}
