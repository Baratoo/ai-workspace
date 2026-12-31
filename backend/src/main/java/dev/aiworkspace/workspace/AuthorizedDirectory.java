package dev.aiworkspace.workspace;

import java.nio.file.Path;
import java.time.Instant;

/** Raiz que o usuário escolheu no seletor nativo; {@code path} é sempre o caminho real. */
public record AuthorizedDirectory(String id, String path, Kind kind, Instant createdAt) {

    /** PROJECT nasce e some com um projeto individual; COLLECTION agrupa vários projetos. */
    public enum Kind {
        PROJECT,
        COLLECTION
    }

    public Path root() {
        return Path.of(path);
    }
}
