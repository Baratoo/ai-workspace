package dev.aiworkspace.workspace;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.aiworkspace.TestFiles;
import dev.aiworkspace.shared.Hashes;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class SafeWriterTest {

    @TempDir Path temp;
    private Path root;
    private Path file;
    private final SafeWriter writer = new SafeWriter(new AuthorizedPathResolver());

    @BeforeEach
    void createFile() throws Exception {
        root = Files.createDirectory(temp.toRealPath().resolve("projeto"));
        file = Files.writeString(root.resolve("CLAUDE.md"), "original");
    }

    @Test
    void replacesTheFileAndLeavesNoTemporary() throws Exception {
        writer.write(root, "CLAUDE.md", bytes("novo"), hash("original"), current -> {});

        assertThat(file).hasContent("novo");
        assertThat(names()).containsExactly("CLAUDE.md");
    }

    @Test
    void handsTheOldContentToBackupBeforeChangingAnything() {
        writer.write(
                root,
                "CLAUDE.md",
                bytes("novo"),
                hash("original"),
                current -> {
                    assertThat(current).isEqualTo(bytes("original"));
                    assertThat(file).hasContent("original");
                });
    }

    @Test
    void refusesWhenTheFileChangedOutside() throws Exception {
        assertRejected("CHANGED_OUTSIDE", hash("outra versão"));
        assertThat(file).hasContent("original");
    }

    @Test
    void refusesWhenTheFileChangesDuringTheWrite() throws Exception {
        assertThatThrownBy(() ->
                        writer.write(
                                root,
                                "CLAUDE.md",
                                bytes("novo"),
                                hash("original"),
                                current -> replaceContent("de outro programa")))
                .hasMessageContaining("CHANGED_OUTSIDE");
        assertThat(file).hasContent("de outro programa");
        assertThat(names()).containsExactly("CLAUDE.md");
    }

    @Test
    void failedBackupKeepsTheOriginal() throws Exception {
        assertThatThrownBy(() ->
                        writer.write(
                                root,
                                "CLAUDE.md",
                                bytes("novo"),
                                hash("original"),
                                current -> {
                                    throw new IllegalStateException("disco cheio");
                                }))
                .hasMessage("disco cheio");
        assertThat(file).hasContent("original");
        assertThat(names()).containsExactly("CLAUDE.md");
    }

    @Test
    void createsOnlyWhenNothingExists() throws Exception {
        writer.write(root, ".claude/CLAUDE.md", bytes("novo"), null, current -> {});
        assertThat(root.resolve(".claude/CLAUDE.md")).hasContent("novo");

        assertRejected("CHANGED_OUTSIDE", null);
        assertThat(file).hasContent("original");
    }

    @Test
    void refusesReadOnlyFile() throws Exception {
        assertThat(file.toFile().setReadOnly()).isTrue();
        try {
            assertRejected("NOT_WRITABLE", hash("original"));
        } finally {
            assertThat(file.toFile().setWritable(true)).isTrue();
        }
    }

    @Test
    void refusesPathsOutsideTheRoot() {
        assertThatThrownBy(() -> writer.write(root, "../fora.md", bytes("x"), null, current -> {}))
                .hasMessageContaining("ACCESS_DENIED");
        assertThat(temp.resolve("fora.md")).doesNotExist();
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void refusesFolderThatIsAJunction() throws Exception {
        var outside = Files.createDirectory(temp.toRealPath().resolve("fora"));
        TestFiles.createJunction(root.resolve(".claude"), outside);

        assertThatThrownBy(() ->
                        writer.write(root, ".claude/CLAUDE.md", bytes("x"), null, current -> {}))
                .hasMessageContaining("ACCESS_DENIED");
        assertThat(outside.resolve("CLAUDE.md")).doesNotExist();
    }

    private void assertRejected(String code, String expectedHash) {
        assertThatThrownBy(
                        () -> writer.write(root, "CLAUDE.md", bytes("novo"), expectedHash, c -> {}))
                .hasMessageContaining(code);
    }

    private void replaceContent(String text) {
        try {
            Files.writeString(file, text);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private java.util.List<String> names() throws Exception {
        try (var stream = Files.list(root)) {
            return stream.map(path -> path.getFileName().toString()).toList();
        }
    }

    private static byte[] bytes(String text) {
        return text.getBytes(UTF_8);
    }

    private static String hash(String text) {
        return Hashes.sha256(bytes(text));
    }
}
