package dev.aiworkspace.change;

import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.DataCipher;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Conteúdo de arquivos, cifrado e guardado uma vez só, mesmo que apareça em várias operações. */
@Component
public class ObjectStore {

    private final Path folder;
    private final DataCipher cipher;

    ObjectStore(@Value("${app.data-dir}") Path dataDirectory, DataCipher cipher) {
        this.folder = dataDirectory.resolve("objects");
        this.cipher = cipher;
    }

    public String put(byte[] content) {
        var name = cipher.name(content);
        var target = folder.resolve(name);
        try {
            if (!Files.exists(target)) {
                Files.createDirectories(folder);
                var temporary = folder.resolve(UUID.randomUUID() + ".tmp");
                Files.write(temporary, cipher.encrypt(content));
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
            }
            return name;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Nome que o conteúdo teria, sem guardar. */
    public String nameOf(byte[] content) {
        return cipher.name(content);
    }

    public byte[] get(String name) {
        try {
            if (!name.matches("[0-9a-f]{64}")) {
                throw missing();
            }
            return cipher.decrypt(Files.readAllBytes(folder.resolve(name)));
        } catch (IOException | GeneralSecurityException e) {
            throw missing();
        }
    }

    /** Apaga o que nenhum registro usa mais. */
    public void retainOnly(Set<String> names) {
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (var stream = Files.newDirectoryStream(folder)) {
            for (var file : stream) {
                if (!names.contains(file.getFileName().toString())) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException e) {
            // Ocupar espaço é o único efeito; a próxima abertura tenta de novo.
        }
    }

    private static ApiException missing() {
        return ApiException.notFound("Esta versão não está mais disponível.");
    }
}
