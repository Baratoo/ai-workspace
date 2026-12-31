package dev.aiworkspace.change;

import java.nio.file.Path;
import java.util.Arrays;

/**
 * Mudança em um arquivo.
 *
 * @param before conteúdo que o usuário viu; nulo se o arquivo não existia
 * @param after conteúdo novo; nulo para apagar
 */
public record FileChange(Path root, String path, byte[] before, byte[] after) {

    boolean changes() {
        return !Arrays.equals(before, after);
    }

    FileChange reversed() {
        return new FileChange(root, path, after, before);
    }
}
