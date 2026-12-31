package dev.aiworkspace.skill;

import dev.aiworkspace.shared.Hashes;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;

/** Arquivo de uma Skill, com caminho relativo separado por {@code /}. */
record SkillFile(String path, byte[] content) {

    boolean isText() {
        for (var value : content) {
            if (value == 0) {
                return false;
            }
        }
        return true;
    }

    String text() {
        return new String(content, StandardCharsets.UTF_8);
    }

    /** Identifica o conjunto de arquivos: muda se qualquer nome ou conteúdo mudar. */
    static String fingerprint(List<SkillFile> files) {
        var lines = new StringBuilder();
        files.stream()
                .sorted(Comparator.comparing(SkillFile::path))
                .forEach(file ->
                        lines.append(file.path())
                                .append('\0')
                                .append(Hashes.sha256(file.content()))
                                .append('\n'));
        return Hashes.sha256(lines.toString().getBytes(StandardCharsets.UTF_8));
    }
}
