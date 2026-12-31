package dev.aiworkspace.instructions;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.BackendTest;
import dev.aiworkspace.TestFiles;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

class InstructionsApiTest extends BackendTest {

    @TempDir Path temp;
    private Path file;
    private String base;

    @BeforeEach
    void createProject() throws Exception {
        var project = Files.createDirectory(temp.toRealPath().resolve("app"));
        file = project.resolve("CLAUDE.md");
        base = "/api/projects/" + addProject(project) + "/instructions";
    }

    @Test
    void savesKeepsBackupAndRestoresExactBytes() throws Exception {
        var original = "\uFEFF# Título\r\nçã\r\n".getBytes(UTF_8);
        Files.write(file, original);
        var opened = open();
        assertThat(opened.get("text").asString()).isEqualTo("# Título\nçã\n");

        var saved = save("# Título\nnovo\n", opened.get("hash").asString());

        assertThat(saved.statusCode()).isEqualTo(200);
        assertThat(Files.readAllBytes(file))
                .isEqualTo("\uFEFF# Título\r\nnovo\r\n".getBytes(UTF_8));

        var backup = get(base + "/project/backups").get(0).get("id").asString();
        assertThat(get(base + "/project/backups/" + backup).get("text").asString())
                .isEqualTo("# Título\nçã\n");
        var restored =
                post(
                        base + "/project/backups/" + backup + "/restore",
                        java.util.Map.of("baseHash", body(saved).get("hash").asString()));
        assertThat(restored.statusCode()).isEqualTo(200);
        assertThat(Files.readAllBytes(file)).isEqualTo(original);
        assertThat(get(base + "/project/backups")).hasSize(2);
    }

    @Test
    void restoresAFileDeletedOutside() throws Exception {
        Files.writeString(file, "v1");
        save("v2", open().get("hash").asString());
        Files.delete(file);

        var backup = get(base + "/project/backups").get(0).get("id").asString();
        var restored =
                post(
                        base + "/project/backups/" + backup + "/restore",
                        new HashMap<String, String>());

        assertThat(restored.statusCode()).isEqualTo(200);
        assertThat(file).hasContent("v1");
    }

    @Test
    void refusesToOverwriteExternalChange() throws Exception {
        Files.writeString(file, "um");
        var hash = open().get("hash").asString();
        Files.writeString(file, "dois");

        var response = save("três", hash);

        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(body(response).get("code").asString()).isEqualTo("CHANGED_OUTSIDE");
        assertThat(file).hasContent("dois");
        assertThat(get(base + "/project/backups")).isEmpty();
    }

    @Test
    void createsMissingFileOnlyIfStillMissing() throws Exception {
        assertThat(open().get("exists").asBoolean()).isFalse();
        assertThat(save("novo\n", null).statusCode()).isEqualTo(200);
        assertThat(file).hasContent("novo\n");
        assertThat(save("outro", null).statusCode()).isEqualTo(409);
    }

    @Test
    void explainsWhyAFileIsReadOnly() throws Exception {
        Files.write(file, new byte[] {'a', (byte) 0xE7, 'b'});
        assertReadOnly("UTF-8");
        Files.writeString(file, "a\r\nb\nc");
        assertReadOnly("finais de linha");
        Files.writeString(file, "x".repeat(512 * 1024 + 1));
        assertReadOnly("512 KB");
        assertThat(save("menor", "0".repeat(64)).statusCode()).isEqualTo(409);
    }

    @Test
    void savingAReadOnlyDocumentIsRefusedEvenWithTheRightHash() throws Exception {
        var mixed = "a\r\nb\nc";
        Files.writeString(file, mixed);

        assertThat(save("x", open().get("hash").asString()).statusCode()).isEqualTo(422);
        assertThat(Files.readString(file)).isEqualTo(mixed);
    }

    @Test
    void refusesTextAboveTheLimit() throws Exception {
        assertThat(save("ç".repeat(300 * 1024), null).statusCode()).isEqualTo(422);
        assertThat(file).doesNotExist();
    }

    @Test
    void personalInstructionsNeedConsentAndAreNeverWritten() throws Exception {
        TestFiles.write(CLAUDE_HOME.resolve("CLAUDE.md"), "pessoal");
        assertThat(get(base).toString()).doesNotContain("personal");

        post("/api/personal-config", java.util.Map.of());
        try {
            assertThat(get(base).toString()).contains("personal");
            var opened = get(base + "/personal");
            assertThat(opened.get("editable").asBoolean()).isFalse();
            var body = java.util.Map.of("text", "x", "baseHash", opened.get("hash").asString());
            assertThat(send("PUT", base + "/personal", body).statusCode()).isEqualTo(422);
            assertThat(CLAUDE_HOME.resolve("CLAUDE.md")).hasContent("pessoal");
        } finally {
            send(request("/api/personal-config").DELETE());
            Files.delete(CLAUDE_HOME.resolve("CLAUDE.md"));
        }
    }

    @Test
    void backupsBelongToOneFileAndKeepTheLatestTwenty() throws Exception {
        Files.writeString(file, "v0");
        for (var i = 1; i <= 22; i++) {
            assertThat(save("v" + i, open().get("hash").asString()).statusCode()).isEqualTo(200);
        }
        var backups = get(base + "/project/backups");
        assertThat(backups).hasSize(20);
        var newest = backups.get(0).get("id").asString();
        assertThat(get(base + "/project/backups/" + newest).get("text").asString())
                .isEqualTo("v21");
        assertThat(send(request(base + "/local/backups/" + newest)).statusCode()).isEqualTo(404);
    }

    private void assertReadOnly(String reason) throws Exception {
        var opened = open();
        assertThat(opened.get("editable").asBoolean()).isFalse();
        assertThat(opened.get("reason").asString()).contains(reason);
    }

    private JsonNode open() throws Exception {
        return get(base + "/project");
    }

    private HttpResponse<String> save(String text, String hash) throws Exception {
        var body = new HashMap<String, String>();
        body.put("text", text);
        body.put("baseHash", hash);
        return send("PUT", base + "/project", body);
    }
}
