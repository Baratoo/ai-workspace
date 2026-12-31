package dev.aiworkspace.workspace;

import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Hashes;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Único ponto que grava em arquivos do usuário.
 *
 * <p>O arquivo é trocado inteiro ou não muda: o conteúdo novo é escrito ao lado e entra no lugar
 * por renomeação. Entre a última conferência e a troca resta uma janela mínima; o backup cobre a
 * versão conferida.
 */
@Component
public class SafeWriter {

    private final AuthorizedPathResolver resolver;

    SafeWriter(AuthorizedPathResolver resolver) {
        this.resolver = resolver;
    }

    /**
     * @param expectedHash SHA-256 da versão que o usuário viu; nulo exige que o arquivo não exista
     * @param backup recebe o conteúdo atual antes de qualquer mudança; se falhar, nada é gravado
     */
    public void write(
            Path root,
            String relativePath,
            byte[] content,
            String expectedHash,
            Consumer<byte[]> backup) {
        var target = resolver.resolveForWrite(root, relativePath);
        Path temporary = null;
        try {
            var current = read(target);
            requireSame(current, expectedHash);
            if (current != null) {
                if (!Files.isWritable(target)) {
                    throw notWritable();
                }
                backup.accept(current);
            }
            temporary =
                    target.resolveSibling(
                            "." + target.getFileName() + "." + UUID.randomUUID() + ".aiw-tmp");
            writeAndFlush(temporary, content);
            requireSame(read(target), expectedHash);
            if (expectedHash == null) {
                Files.move(temporary, target); // falha se alguém criou o arquivo agora
            } else {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
            }
        } catch (FileAlreadyExistsException e) {
            throw changedOutside();
        } catch (IOException e) {
            throw failed(e, "Não foi possível gravar. O arquivo original não foi alterado.");
        } finally {
            deleteQuietly(temporary);
        }
    }

    /** Se o arquivo ainda é o esperado; hash nulo quer dizer que não deve existir. */
    public boolean matches(Path root, String relativePath, String expectedHash) {
        if (!Files.exists(root.resolve(relativePath), LinkOption.NOFOLLOW_LINKS)) {
            return expectedHash == null;
        }
        try {
            var current = Files.readAllBytes(resolver.resolveInside(root, relativePath));
            return Hashes.sha256(current).equals(expectedHash);
        } catch (IOException e) {
            return false;
        }
    }

    /** Apaga o arquivo e as pastas que ficarem vazias, sem subir além da primeira. */
    public void delete(Path root, String relativePath, String expectedHash) {
        var target = resolver.resolveInside(root, relativePath);
        if (!target.equals(root.resolve(relativePath)) || !Files.isRegularFile(target)) {
            throw ApiException.accessDenied(); // passaria por um link
        }
        try {
            requireSame(read(target), expectedHash);
            if (!Files.isWritable(target)) {
                throw notWritable();
            }
            Files.delete(target);
        } catch (IOException e) {
            throw failed(e, "Não foi possível apagar. O arquivo não foi alterado.");
        }
        var folder = target.getParent();
        while (root.relativize(folder).getNameCount() > 1) {
            try {
                Files.delete(folder); // falha se não estiver vazia, e é isso que se quer
            } catch (IOException e) {
                return;
            }
            folder = folder.getParent();
        }
    }

    public static ApiException changedOutside() {
        return ApiException.conflict(
                "CHANGED_OUTSIDE",
                "O arquivo mudou fora do aplicativo depois que você o abriu. Nada foi gravado.");
    }

    private static ApiException notWritable() {
        return new ApiException(
                HttpStatus.FORBIDDEN, "NOT_WRITABLE", "O arquivo está protegido contra gravação.");
    }

    private static ApiException failed(IOException cause, String detail) {
        LoggerFactory.getLogger(SafeWriter.class)
                .warn("Falha ao gravar: {}", cause.getClass().getSimpleName());
        return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "WRITE_FAILED", detail);
    }

    private static void requireSame(byte[] current, String expectedHash) {
        var hash = current == null ? null : Hashes.sha256(current);
        if (hash == null ? expectedHash != null : !hash.equals(expectedHash)) {
            throw changedOutside();
        }
    }

    private static byte[] read(Path target) throws IOException {
        return Files.exists(target, LinkOption.NOFOLLOW_LINKS) ? Files.readAllBytes(target) : null;
    }

    private static void writeAndFlush(Path file, byte[] content) throws IOException {
        try (var channel =
                FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            var buffer = ByteBuffer.wrap(content);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true); // no disco antes da troca, para resistir a queda de energia
        }
    }

    private static void deleteQuietly(Path temporary) {
        if (temporary != null) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException ignored) {
                // Sobra um arquivo .aiw-tmp; o original está intacto.
            }
        }
    }
}
