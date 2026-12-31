package dev.aiworkspace.resource;

import dev.aiworkspace.shared.Hashes;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;

/** Arquivo de um recurso, com caminho relativo separado por {@code /}. */
public record ResourceFile(String path, byte[] content) {

    public boolean isText() {
        for (var value : content) {
            if (value == 0) {
                return false;
            }
        }
        return true;
    }

    public String text() {
        return new String(content, StandardCharsets.UTF_8);
    }

    /** Identifica o conjunto de arquivos: muda se qualquer nome ou conteúdo mudar. */
    public static String fingerprint(List<ResourceFile> files) {
        var lines = new StringBuilder();
        files.stream()
                .sorted(Comparator.comparing(ResourceFile::path))
                .forEach(file ->
                        lines.append(file.path())
                                .append('\0')
                                .append(Hashes.sha256(file.content()))
                                .append('\n'));
        return Hashes.sha256(lines.toString().getBytes(StandardCharsets.UTF_8));
    }
}
