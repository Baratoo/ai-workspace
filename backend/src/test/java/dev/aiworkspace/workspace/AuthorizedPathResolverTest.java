package dev.aiworkspace.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AuthorizedPathResolverTest {

    @TempDir Path temp;

    private final AuthorizedPathResolver resolver = new AuthorizedPathResolver();
    private Path root;
    private Path outside;

    @BeforeEach
    void createFolders() throws Exception {
        var base = temp.toRealPath();
        root = Files.createDirectories(base.resolve("projeto"));
        outside = Files.createDirectories(base.resolve("projeto-secreto"));
        Files.createDirectories(root.resolve("src"));
        Files.writeString(root.resolve("notas.txt"), "ok");
        Files.writeString(outside.resolve("segredo.txt"), "segredo");
    }

    @Test
    void resolvesPathsInsideTheRoot() {
        assertThat(resolver.resolveInside(root, "")).isEqualTo(root);
        assertThat(resolver.resolveInside(root, "src")).isEqualTo(root.resolve("src"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "..",
                "../projeto-secreto",
                "src/../../projeto-secreto/segredo.txt",
                "src/..",
                "/",
                "//servidor/pasta",
                "C:/Windows",
                "C:",
                "notas.txt:fluxo",
                "notas.txt::$DATA",
                "a\0b"
            })
    void deniesEscapesAndSpecialPaths(String attempt) {
        assertThatThrownBy(() -> resolver.resolveInside(root, attempt))
                .isInstanceOf(WorkspaceException.class)
                .hasMessageContaining("ACCESS_DENIED");
    }

    @EnabledOnOs(OS.WINDOWS)
    @ParameterizedTest
    @ValueSource(
            strings = {
                "..\\projeto-secreto",
                "\\Windows",
                "\\\\?\\C:\\Windows",
                "NUL",
                "con",
                "src/NUL.txt",
                "COM1"
            })
    void deniesWindowsSpecificEscapes(String attempt) {
        assertThatThrownBy(() -> resolver.resolveInside(root, attempt))
                .isInstanceOf(WorkspaceException.class);
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void deniesJunctionThatLeavesTheRoot() throws Exception {
        createJunction(root.resolve("atalho"), outside);

        assertThatThrownBy(() -> resolver.resolveInside(root, "atalho"))
                .hasMessageContaining("ACCESS_DENIED");
        assertThatThrownBy(() -> resolver.resolveInside(root, "atalho/segredo.txt"))
                .hasMessageContaining("ACCESS_DENIED");
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void deniesRootReplacedByJunctionAfterAuthorization() throws Exception {
        var authorized = resolver.resolveRoot(outside.toString());
        Files.delete(outside.resolve("segredo.txt"));
        Files.delete(outside);
        createJunction(outside, root);

        assertThatThrownBy(() -> resolver.resolveInside(authorized, ""))
                .hasMessageContaining("ACCESS_DENIED");
    }

    @Test
    void refusesUnsuitableRoots() {
        for (var raw :
                new String[] {
                    "relativo",
                    "\\\\servidor\\pasta",
                    "//servidor/pasta",
                    root.getRoot().toString(),
                    root.resolve("notas.txt").toString(),
                    root.resolve("inexistente").toString()
                }) {
            assertThatThrownBy(() -> resolver.resolveRoot(raw))
                    .as(raw)
                    .hasMessageContaining("INVALID_DIRECTORY");
        }
    }

    static void createJunction(Path link, Path target) throws Exception {
        var process =
                new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString())
                        .redirectErrorStream(true)
                        .start();
        process.getInputStream().readAllBytes();
        assertThat(process.waitFor()).isZero();
    }
}
