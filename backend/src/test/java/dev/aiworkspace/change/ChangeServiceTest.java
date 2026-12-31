package dev.aiworkspace.change;

import static dev.aiworkspace.TestFiles.write;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.aiworkspace.BackendTest;
import dev.aiworkspace.TestFiles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

class ChangeServiceTest extends BackendTest {

    private static final String SECRET = "SEGREDO-mudanca-7c1";

    @TempDir Path temp;
    @Autowired ChangeService changes;
    @Autowired OperationRepository operations;
    @Autowired FailingListener listener;
    @Autowired ChangeCleanup cleanup;
    @Autowired ObjectStore objects;

    @Value("${app.data-dir}")
    Path data;

    private Path root;
    private String projectId;

    @TestConfiguration
    static class Configuration {
        @Bean
        FailingListener failingListener() {
            return new FailingListener();
        }
    }

    /** Simula um registro que falha depois de os arquivos terem sido gravados. */
    static class FailingListener implements ChangeListener {
        boolean fail;

        @Override
        public void applied(Draft draft) {
            if (fail) {
                throw new IllegalStateException("registro falhou");
            }
        }

        @Override
        public void undone(Draft draft) {}
    }

    @BeforeEach
    void createProject() throws Exception {
        listener.fail = false;
        root = Files.createDirectory(temp.toRealPath().resolve("app"));
        projectId = addProject(root);
        write(root.resolve("a.md"), "um");
        write(root.resolve("b.md"), "dois");
    }

    @Test
    void appliesSeveralFilesAndUndoesThem() throws Exception {
        var preview =
                changes.plan(
                        draft(
                                change("a.md", "um", "UM"),
                                change("b.md", "dois", null),
                                change(".claude/skills/x/SKILL.md", null, "novo")));
        assertThat(files()).containsExactly("a.md", "b.md"); // prévia não grava

        var operation = changes.apply(preview.id(), preview.fingerprint());
        assertThat(files()).containsExactly(".claude/skills/x/SKILL.md", "a.md");
        assertThat(root.resolve("a.md")).hasContent("UM");

        var undo = changes.planUndo(operation);
        changes.apply(undo.id(), undo.fingerprint());
        assertThat(files()).containsExactly("a.md", "b.md");
        assertThat(root.resolve("a.md")).hasContent("um");
        assertThat(root.resolve("b.md")).hasContent("dois");
        assertThatThrownBy(() -> changes.planUndo(operation))
                .hasMessageContaining("ALREADY_UNDONE");
    }

    @Test
    void failureInTheMiddleRestoresWhatWasWritten() throws Exception {
        var preview =
                changes.plan(draft(change("a.md", "um", "UM"), change("b.md", "dois", "DOIS")));
        write(root.resolve("b.md"), "de fora");

        assertThatThrownBy(() -> changes.apply(preview.id(), preview.fingerprint()))
                .hasMessageContaining("CHANGED_OUTSIDE");

        assertThat(root.resolve("a.md")).hasContent("um");
        assertThat(root.resolve("b.md")).hasContent("de fora");
        assertThat(operations.find(projectId, 10)).isEmpty();
    }

    @Test
    void failureAfterWritingRestoresEverything() throws Exception {
        listener.fail = true;
        var preview = changes.plan(draft(change("a.md", "um", null), change("n.md", null, "novo")));

        assertThatThrownBy(() -> changes.apply(preview.id(), preview.fingerprint()))
                .hasMessage("registro falhou");

        assertThat(files()).containsExactly("a.md", "b.md");
        assertThat(root.resolve("a.md")).hasContent("um");
        assertThat(operations.find(projectId, 10)).isEmpty();
    }

    @Test
    void aCrashInTheMiddleGoesBackOnTheNextStart() throws Exception {
        crash(
                change("a.md", "um", "UM"),
                change("n.md", null, "novo"),
                change("b.md", "dois", null));
        write(root.resolve("a.md"), "UM");
        write(root.resolve("n.md"), "novo"); // caiu antes de apagar b.md
        assertThat(operations.find(projectId, 10)).isEmpty();

        cleanup.clean();

        assertThat(files()).containsExactly("a.md", "b.md");
        assertThat(root.resolve("a.md")).hasContent("um");
        var operation = operations.find(projectId, 10).getFirst();
        assertThat(operation.title()).isEqualTo("Interrompida: Teste");
        assertThat(operation.undoneAt()).isNotNull();
        assertThat(operations.lastWritten(root.toString(), "a.md")).isEmpty();
        assertThat(operations.pending()).isEmpty();
    }

    @Test
    void recoveryNeverOverwritesLaterChangesAndKeepsTheOriginal() throws Exception {
        crash(change("a.md", "um", "UM"), change("b.md", "dois", "DOIS"));
        write(root.resolve("a.md"), "UM");
        write(root.resolve("b.md"), "editado depois");

        cleanup.clean();

        assertThat(root.resolve("a.md")).hasContent("um");
        assertThat(root.resolve("b.md")).hasContent("editado depois");
        var operation = operations.find(projectId, 10).getFirst();
        assertThat(operation.undoneAt()).isNull();
        assertThat(changes.files(operation.id())).extracting("before").contains("dois");
    }

    /** O que fica no banco e no cofre se o aplicativo cair logo depois de começar a gravar. */
    private void crash(FileChange... files) {
        var stored =
                java.util.Arrays.stream(files)
                        .map(file ->
                                new OperationRepository.StoredFile(
                                        root,
                                        file.path(),
                                        file.before() == null ? null : objects.put(file.before()),
                                        file.after() == null ? null : objects.put(file.after())))
                        .toList();
        operations.insertPending(java.util.UUID.randomUUID().toString(), draft(files), stored);
    }

    @Test
    void undoRefusesWhenTheFileChangedLater() throws Exception {
        var preview = changes.plan(draft(change("a.md", "um", "UM")));
        var operation = changes.apply(preview.id(), preview.fingerprint());
        write(root.resolve("a.md"), "editado depois");

        var undo = changes.planUndo(operation);
        assertThatThrownBy(() -> changes.apply(undo.id(), undo.fingerprint()))
                .hasMessageContaining("CHANGED_OUTSIDE");
        assertThat(root.resolve("a.md")).hasContent("editado depois");
    }

    @Test
    void needsTheExactPreview() throws Exception {
        var preview = changes.plan(draft(change("a.md", "um", "UM")));
        assertThatThrownBy(() -> changes.apply(preview.id(), "outra"))
                .hasMessageContaining("PREVIEW_EXPIRED");
        assertThatThrownBy(() -> changes.plan(draft(change("a.md", "um", "um"))))
                .hasMessageContaining("NO_CHANGES");
        assertThat(root.resolve("a.md")).hasContent("um");
    }

    @Test
    void losesTheRightToWriteWhenTheProjectIsRemoved() throws Exception {
        var preview = changes.plan(draft(change("a.md", "um", "UM")));
        send(request("/api/projects/" + projectId).DELETE());
        assertThatThrownBy(() -> changes.apply(preview.id(), preview.fingerprint()))
                .hasMessageContaining("ACCESS_DENIED");
        assertThat(root.resolve("a.md")).hasContent("um");
    }

    @Test
    void personalFolderNeedsItsOwnPermission() throws Exception {
        var file = new FileChange(CLAUDE_HOME, "rules/x.md", null, "x".getBytes(UTF_8));
        var draft = Draft.of("rule.create", null, "x", List.of(file));
        assertThatThrownBy(() -> changes.plan(draft)).hasMessageContaining("ACCESS_DENIED");
        post("/api/personal-config", Map.of());
        assertThatThrownBy(() -> changes.plan(draft)).hasMessageContaining("ACCESS_DENIED");
        post("/api/personal-config/write", Map.of());
        assertThat(changes.plan(draft).files()).hasSize(1);

        // Tirar a leitura tira também a gravação.
        send(request("/api/personal-config").DELETE());
        assertThatThrownBy(() -> changes.plan(draft)).hasMessageContaining("ACCESS_DENIED");
        post("/api/personal-config", Map.of());
        assertThat(get("/api/personal-config").get("writable").asBoolean()).isFalse();
        send(request("/api/personal-config").DELETE());
    }

    @Test
    void secretsNeverReachThePreviewNorTheDiskInClearText() throws Exception {
        var before = "{\"env\": {\"T\": \"" + SECRET + "\"}}";
        var after = "{\"env\": {\"T\": \"" + SECRET + "\"}, \"model\": \"opus\"}";
        write(root.resolve(".claude/settings.json"), before);
        var preview = changes.plan(draft(change(".claude/settings.json", before, after)));
        assertThat(preview.toString()).doesNotContain(SECRET).contains("opus", "•••");
        changes.apply(preview.id(), preview.fingerprint());

        try (var walk = Files.walk(data)) {
            for (var file : walk.filter(Files::isRegularFile).toList()) {
                assertThat(
                                new String(
                                        Files.readAllBytes(file),
                                        java.nio.charset.StandardCharsets.ISO_8859_1))
                        .as(file.toString())
                        .doesNotContain(SECRET);
            }
        }
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void neverWritesNorDeletesThroughAJunction() throws Exception {
        var outside = Files.createDirectory(temp.toRealPath().resolve("fora"));
        write(outside.resolve("x.md"), "importante");
        TestFiles.createJunction(root.resolve("atalho"), outside);

        for (var after : new String[] {"novo", null}) {
            var preview = changes.plan(draft(change("atalho/x.md", "importante", after)));
            assertThatThrownBy(() -> changes.apply(preview.id(), preview.fingerprint()))
                    .hasMessageContaining("ACCESS_DENIED");
        }
        assertThat(outside.resolve("x.md")).hasContent("importante");
    }

    private Draft draft(FileChange... files) {
        return Draft.of("test", projectId, "Teste", List.of(files));
    }

    private FileChange change(String path, String before, String after) {
        return new FileChange(
                root,
                path,
                before == null ? null : before.getBytes(UTF_8),
                after == null ? null : after.getBytes(UTF_8));
    }

    private List<String> files() throws Exception {
        try (var walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile)
                    .map(path -> root.relativize(path).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        }
    }
}
