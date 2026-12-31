package dev.aiworkspace;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

public final class TestFiles {

    private TestFiles() {}

    /** Junction do Windows: diferente de link simbólico, não exige privilégio para criar. */
    public static void createJunction(Path link, Path target) throws Exception {
        var process =
                new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString())
                        .redirectErrorStream(true)
                        .start();
        process.getInputStream().readAllBytes();
        assertThat(process.waitFor()).isZero();
    }

    /** Cria o arquivo e as pastas acima dele. */
    public static Path write(Path file, String content) throws Exception {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }
}
