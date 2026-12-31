package dev.aiworkspace.history;

import static dev.aiworkspace.TestFiles.write;
import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.git.GitTest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.JsonNode;

class TimelineApiTest extends GitTest {

    private static final String SECRET = "SEGREDO-linha-do-tempo";

    @Value("${app.data-dir}")
    Path data;

    private String projectId;

    @BeforeEach
    void addRepository(@Autowired JdbcClient jdbc) throws Exception {
        // O banco é comum a todas as classes, e a linha do tempo mostra todos os projetos.
        jdbc.sql("DELETE FROM operation").update();
        projectId = addProject(repository);
    }

    @AfterEach
    void removeProjects() throws Exception {
        for (var project : get("/api/projects")) {
            send(request("/api/projects/" + project.get("id").asString()).DELETE());
        }
        send(request("/api/personal-config").DELETE());
        FileSystemUtils.deleteRecursively(CLAUDE_HOME);
        Files.createDirectories(CLAUDE_HOME);
    }

    @Test
    void describesCommitsByWhatChangedInClaudeCode() throws Exception {
        settings(
                "{\"model\":\"opus\",\"env\":{\"T\":\""
                        + SECRET
                        + "\"},\"permissions\":{\"allow\":[\"Read\"]}}");
        write(repository.resolve(".claude/skills/deploy/SKILL.md"), "um");
        write(repository.resolve(".claude/skills/deploy/a.txt"), "um");
        write(repository.resolve("CLAUDE.md"), "x");
        git("add", ".");
        commit("ambiente");
        settings(
                "{\"model\":\"sonnet\",\"env\":{\"T\":\""
                        + SECRET
                        + "2\"},\"permissions\":{\"allow\":[\"Read\",\"Bash(git push *)\"]},"
                        + "\"hooks\":{\"PreToolUse\":[{\"matcher\":\"Bash\",\"hooks\":[{\"type\":\"command\",\"command\":\"x --token "
                        + SECRET
                        + "\"}]}]}}");
        write(
                repository.resolve(".mcp.json"),
                "{\"mcpServers\":{\"banco\":{\"command\":\"npx\",\"env\":{\"P\":\""
                        + SECRET
                        + "\"}}}}");
        git("rm", "-r", "-q", ".claude/skills/deploy");
        git("add", ".");
        commit("evolui");

        var timeline = timeline("");
        assertThat(timeline.toString()).doesNotContain(SECRET);
        assertThat(titles(timeline)).containsExactly("evolui", "ambiente");
        assertThat(changes(timeline.at("/entries/0")))
                .containsExactlyInAnyOrder(
                        "SKILL REMOVED deploy [\"2 arquivos\"]",
                        "HOOK ADDED PreToolUse [\"Bash → command: x --token •••\"]",
                        "PERMISSION ADDED allow [\"Bash(git push *)\"]",
                        "SETTING MODIFIED model [\"opus → sonnet\"]",
                        "SETTING MODIFIED env.T [\"valor oculto\"]",
                        "MCP ADDED banco []");
        assertThat(changes(timeline.at("/entries/1")))
                .contains("SKILL ADDED deploy [\"2 arquivos\"]", "INSTRUCTIONS ADDED CLAUDE.md []");

        assertThat(titles(timeline("&code=true"))).containsExactly("evolui", "ambiente", "x");
        assertThat(titles(timeline("&kinds=INSTRUCTIONS"))).containsExactly("ambiente");
        assertThat(timeline("&limit=1").get("more").asBoolean()).isTrue();
        assertThat(titles(timeline("&from=2100-01-01T00:00:00Z"))).isEmpty();

        var compare =
                get(
                        "/api/projects/"
                                + projectId
                                + "/history/compare?from="
                                + timeline.at("/entries/1/commit").asString()
                                + "&to="
                                + timeline.at("/entries/0/commit").asString());
        assertThat(compare).hasSize(6);
    }

    @Test
    void recordsFilesOutsideGitOnlyWhenTheyChange() throws Exception {
        write(repository.resolve("CLAUDE.md"), "versionado");
        git("add", ".");
        commit();
        var local =
                write(
                        repository.resolve(".claude/settings.local.json"),
                        "{\"env\":{\"T\":\"" + SECRET + "\"}}");
        assertThat(ofType(timeline(""), "LOCAL")).isEmpty(); // primeira vez: só a base
        assertThat(ofType(timeline(""), "LOCAL")).isEmpty();

        write(local, "{\"env\":{\"T\":\"" + SECRET + "\"},\"model\":\"opus\"}");
        write(repository.resolve("CLAUDE.md"), "mudou, mas é do Git");
        var entries = ofType(timeline(""), "LOCAL");
        assertThat(entries).hasSize(1);
        assertThat(changes(entries.getFirst())).containsExactly("SETTING ADDED model [\"opus\"]");
        var versions = get("/api/timeline/local/" + entries.getFirst().get("localId").asLong());
        assertThat(versions.get("after").asString()).contains("opus", "•••");
        assertThat(versions.toString()).doesNotContain(SECRET);

        Files.delete(local);
        assertThat(changes(ofType(timeline(""), "LOCAL").getFirst()).getFirst())
                .contains("REMOVED");
        assertNoSecretOnDisk();
    }

    @Test
    void appOperationsAppearOnceAndUndoToo() throws Exception {
        var plain = Files.createDirectory(base.resolve("sem-git"));
        var id = addProject(plain);
        get("/api/timeline?projectId=" + id);
        var ref = Map.of("kind", "RULE", "scope", "PROJECT", "projectId", id, "path", "r.md");
        var operation = apply(post("/api/resources/create", Map.of("ref", ref, "text", "x\n")));

        var entries = get("/api/timeline?projectId=" + id).get("entries");
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).get("type").asString()).isEqualTo("OPERATION");
        assertThat(entries.at("/0/changes/0/kind").asString()).isEqualTo("RULE");
        assertThat(get("/api/operations/" + operation + "/files").at("/0/after").asString())
                .isEqualTo("x\n");

        apply(post("/api/operations/" + operation + "/undo", Map.of()));
        entries = get("/api/timeline?projectId=" + id).get("entries");
        assertThat(entries).hasSize(2);
        assertThat(entries.get(1).get("undone").asBoolean()).isTrue();
    }

    @Test
    void joinsProjectsAndPersonalConfiguration() throws Exception {
        write(repository.resolve("CLAUDE.md"), "x");
        git("add", ".");
        commit("instruções");
        post("/api/personal-config", Map.of());
        get("/api/timeline");
        write(CLAUDE_HOME.resolve("skills/minha/SKILL.md"), "x");
        write(CLAUDE_HOME.resolve("skills/synced/conta/SKILL.md"), "da conta");

        var entries = get("/api/timeline").get("entries");
        assertThat(
                        entries.valueStream()
                                .map(entry ->
                                        entry.get("type").asString()
                                                + " "
                                                + entry.get("projectName").asString("")))
                .containsExactly("LOCAL ", "COMMIT repo");
        assertThat(changes(entries.get(0))).containsExactly("SKILL ADDED minha []");

        var local = "/api/timeline/local/" + entries.get(0).get("localId").asString();
        assertThat(send(request(local)).statusCode()).isEqualTo(200);
        send(request("/api/personal-config").DELETE());
        assertThat(send(request(local)).statusCode()).isEqualTo(404);
        assertThat(titles(get("/api/timeline"))).containsExactly("instruções");
    }

    @Test
    void aBrokenProjectDoesNotHideTheOthers() throws Exception {
        write(repository.resolve("CLAUDE.md"), "x");
        git("add", ".");
        commit("instruções");
        var other = Files.createDirectory(base.resolve("outro"));
        run(other, "init");
        run(other, "config", "include.path", "x");
        addProject(other);

        var timeline = get("/api/timeline");
        assertThat(titles(timeline)).containsExactly("instruções");
        assertThat(timeline.get("problems").toString()).contains("outro: ");
    }

    @Test
    void hidesValuesUnderEnvAndHeadersAtAnyLevel() throws Exception {
        settings(
                "{\"x\":{\"a\":{\"env\":{\"FOO\":\""
                        + SECRET
                        + "\"}}},\"lista\":[{\"nome\":\"n\",\"headers\":{\"X\":\""
                        + SECRET
                        + "\"}}]}");
        git("add", ".");
        commit("aninhado");
        var entry = timeline("").at("/entries/0");
        assertThat(entry.toString()).doesNotContain(SECRET);
        assertThat(changes(entry))
                .contains("SETTING ADDED x.a.env.FOO [\"valor oculto\"]")
                .anySatisfy(change -> assertThat(change).contains("lista [\"[{", "nome", "•••"));
    }

    @Test
    void survivesInvalidJsonInOldVersions() throws Exception {
        settings("{quebrado");
        git("add", ".");
        commit("quebra");
        assertThat(changes(timeline("").at("/entries/0")))
                .containsExactly(
                        "SETTING ADDED settings.json [\"JSON inválido em uma das versões\"]");
    }

    private void settings(String json) throws Exception {
        write(repository.resolve(".claude/settings.json"), json);
    }

    private JsonNode timeline(String query) throws Exception {
        return get("/api/timeline?projectId=" + projectId + query);
    }

    private static List<String> titles(JsonNode timeline) {
        return timeline.get("entries")
                .valueStream()
                .map(entry -> entry.get("title").asString(""))
                .toList();
    }

    private static List<JsonNode> ofType(JsonNode timeline, String type) {
        return timeline.get("entries")
                .valueStream()
                .filter(entry -> entry.get("type").asString().equals(type))
                .toList();
    }

    private static List<String> changes(JsonNode entry) {
        return entry.get("changes")
                .valueStream()
                .map(change ->
                        change.get("kind").asString()
                                + " "
                                + change.get("action").asString()
                                + " "
                                + change.get("name").asString()
                                + " "
                                + change.get("details"))
                .toList();
    }

    private void assertNoSecretOnDisk() throws Exception {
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
}
