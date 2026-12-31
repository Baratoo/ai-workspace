package dev.aiworkspace.project;

import java.nio.file.Path;
import java.time.Instant;

/** Projeto cadastrado. O acesso ao disco depende da pasta autorizada {@code directoryId}. */
public record Project(String id, String directoryId, String path, Instant createdAt) {

    public String name() {
        return Path.of(path).getFileName().toString();
    }
}
