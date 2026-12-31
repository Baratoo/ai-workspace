package dev.aiworkspace.workspace;

import dev.aiworkspace.shared.ApiException;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Cria e retira pastas inteiras em um projeto. A pasta aparece ou some de uma vez, por renomeação,
 * e o Claude Code nunca vê uma Skill pela metade.
 */
@Component
public class FolderInstaller {

    private static final int MAX_FILES = 1_000;
    private static final long MAX_BYTES = 50L * 1024 * 1024;

    private final AuthorizedPathResolver resolver;

    FolderInstaller(AuthorizedPathResolver resolver) {
        this.resolver = resolver;
    }

    public boolean exists(Path root, String relativePath) {
        return Files.exists(root.resolve(relativePath), LinkOption.NOFOLLOW_LINKS);
    }

    /** Os caminhos de {@code files} já devem ter sido validados por quem chama. */
    public void create(Path root, String relativePath, Map<String, byte[]> files) {
        if (exists(root, relativePath)) {
            throw alreadyExists();
        }
        var target = resolver.resolveForWrite(root, relativePath);
        var staging = stagingFor(target);
        try {
            Files.createDirectory(staging);
            for (var file : files.entrySet()) {
                var path = staging.resolve(file.getKey()).normalize();
                if (!path.startsWith(staging) || path.equals(staging)) {
                    throw ApiException.accessDenied();
                }
                Files.createDirectories(path.getParent());
                Files.write(path, file.getValue(), StandardOpenOption.CREATE_NEW);
            }
            if (exists(root, relativePath)) {
                throw alreadyExists();
            }
            rename(staging, target);
        } catch (IOException e) {
            throw failed(e, "Não foi possível instalar. Nada ficou pela metade no projeto.");
        } finally {
            deleteQuietly(staging);
        }
    }

    /** Lê a pasta inteira; recusa links, para que nada de fora entre na cópia nem na remoção. */
    public Map<String, byte[]> read(Path root, String relativePath) {
        var folder = resolver.resolveInside(root, relativePath);
        if (!folder.equals(root.resolve(relativePath))) {
            throw hasLink();
        }
        var files = new LinkedHashMap<String, byte[]>();
        var total = new long[1];
        try {
            Files.walkFileTree(
                    folder,
                    new SimpleFileVisitor<>() {
                        @Override
                        public FileVisitResult preVisitDirectory(
                                Path directory, BasicFileAttributes attributes) {
                            return check(attributes);
                        }

                        @Override
                        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
                                throws IOException {
                            check(attributes);
                            total[0] += attributes.size();
                            if (files.size() == MAX_FILES || total[0] > MAX_BYTES) {
                                throw ApiException.rejected(
                                        "TOO_LARGE",
                                        "A pasta cresceu demais para ser guardada. Remova-a pelo"
                                                + " Explorador.");
                            }
                            files.put(
                                    folder.relativize(file).toString().replace('\\', '/'),
                                    Files.readAllBytes(file));
                            return FileVisitResult.CONTINUE;
                        }

                        private FileVisitResult check(BasicFileAttributes attributes) {
                            if (DirectoryLister.isLink(attributes)) {
                                throw hasLink();
                            }
                            return FileVisitResult.CONTINUE;
                        }
                    });
            return files;
        } catch (IOException e) {
            throw failed(e, "Não foi possível ler todos os arquivos da pasta.");
        }
    }

    /** Retira a pasta de uma vez e só depois apaga os arquivos. */
    public void remove(Path root, String relativePath) {
        var folder = resolver.resolveInside(root, relativePath);
        if (!folder.equals(root.resolve(relativePath))) {
            throw hasLink();
        }
        var staging = stagingFor(folder);
        try {
            rename(folder, staging);
        } catch (IOException e) {
            throw failed(e, "Não foi possível remover. Feche programas que usem a pasta.");
        }
        deleteQuietly(staging);
    }

    /** Ao lado da pasta de destino, para que a renomeação seja no mesmo disco. */
    private static Path stagingFor(Path target) {
        return target.getParent().resolveSibling(".aiw-" + UUID.randomUUID());
    }

    /** Antivírus costuma segurar arquivos recém-criados por um instante. */
    private static void rename(Path source, Path target) throws IOException {
        for (var attempt = 1; ; attempt++) {
            try {
                Files.move(source, target);
                return;
            } catch (java.nio.file.AccessDeniedException e) {
                if (attempt == 10) {
                    throw e;
                }
                try {
                    Thread.sleep(100);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    /** Apaga sem atravessar links: de uma junction, remove só a própria junction. */
    static void deleteTree(Path folder) throws IOException {
        Files.walkFileTree(
                folder,
                new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(
                            Path directory, BasicFileAttributes attributes) throws IOException {
                        if (DirectoryLister.isLink(attributes)) {
                            Files.delete(directory);
                            return FileVisitResult.SKIP_SUBTREE;
                        }
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
                            throws IOException {
                        Files.delete(file);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult postVisitDirectory(Path directory, IOException error)
                            throws IOException {
                        if (error != null) {
                            throw error;
                        }
                        Files.delete(directory);
                        return FileVisitResult.CONTINUE;
                    }
                });
    }

    public static void deleteQuietly(Path folder) {
        try {
            if (Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) {
                deleteTree(folder);
            }
        } catch (IOException e) {
            LoggerFactory.getLogger(FolderInstaller.class)
                    .warn("Sobrou uma pasta temporária: {}", folder.getFileName());
        }
    }

    private static ApiException alreadyExists() {
        return ApiException.conflict(
                "SKILL_EXISTS", "O projeto já tem uma Skill com este nome. Nada foi alterado.");
    }

    private static ApiException hasLink() {
        return ApiException.rejected(
                "HAS_LINK", "A pasta contém um link e não será alterada pelo aplicativo.");
    }

    private static ApiException failed(IOException cause, String detail) {
        LoggerFactory.getLogger(FolderInstaller.class)
                .warn("Falha em pasta do projeto: {}", cause.getClass().getSimpleName());
        return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "WRITE_FAILED", detail);
    }
}
