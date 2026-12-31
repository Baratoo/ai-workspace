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

    /** O Git da máquina de teste; os testes do módulo Git usam o programa real. */
    public static Path gitExecutable() {
        var name = System.getProperty("os.name").startsWith("Windows") ? "git.exe" : "git";
        return java.util.stream.Stream.of(System.getenv("PATH").split(java.io.File.pathSeparator))
                .map(folder -> Path.of(folder.replace("\"", ""), name))
                .filter(Files::isRegularFile)
                .findFirst()
                .orElseThrow();
    }

    /** Cria o arquivo e as pastas acima dele. */
    public static Path write(Path file, String content) throws Exception {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }
}
