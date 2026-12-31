package dev.aiworkspace.template;

import static dev.aiworkspace.TestFiles.write;
import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.BackendTest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

class TemplateApiTest extends BackendTest {

    private static final String SECRET = "valor-super-secreto";

    private static final String SETTINGS =
            """
            {
              "model": "opus",
              "env": { "CHAVE": "%s" },
              "permissions": { "allow": ["Bash(git status)"], "deny": ["Read(.env)"] },
              "hooks": {
                "Stop": [{ "hooks": [{ "type": "command", "command": "echo fim" }] }],
                "PreToolUse": [
                  { "hooks": [{ "type": "http", "url": "https://x.dev", "headers": { "X-Chave": "%s" } }] }
                ]
              }
            }
            """
                    .formatted(SECRET, SECRET);

    private static final String MCP =
            """
            { "mcpServers": { "banco": { "command": "npx", "args": ["pacote"], "env": { "SENHA": "%s" } } } }
            """
                    .formatted(SECRET);

    @TempDir Path temp;
    private Path source;
    private Path target;
    private String sourceId;
    private String targetId;

    @BeforeEach
    void create() throws Exception {
        source = Files.createDirectory(temp.toRealPath().resolve("origem"));
        target = Files.createDirectory(temp.toRealPath().resolve("destino"));
        write(source.resolve("CLAUDE.md"), "# Origem\n");
        write(source.resolve(".claude/rules/sub/java.md"), "Use records.\n");
        write(
                source.resolve(".claude/skills/deploy/SKILL.md"),
                "---\nname: deploy\n---\nPublica\n");
        write(source.resolve(".claude/skills/deploy/scripts/a.sh"), "echo oi\n");
        write(source.resolve(".claude/settings.json"), SETTINGS);
        write(source.resolve(".mcp.json"), MCP);
        sourceId = addProject(source);
        targetId = addProject(target);
    }

    private JsonNode environment(String projectId) throws Exception {
        return get("/api/environment?projectId=" + projectId);
    }

    private static List<String> ids(JsonNode items) {
        return items.valueStream()
                .filter(item -> item.path("problem").isNull())
                .map(item -> item.get("id").asString())
                .toList();
    }

    private String template(List<String> items) throws Exception {
        var response =
                post(
                        "/api/templates",
                        Map.of("name", "Base", "projectId", sourceId, "items", items));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return body(response).get("id").asString();
    }

    private static String code(HttpResponse<String> response) {
        return body(response).path("code").asString("");
    }

    private Map<String, String> states(String path) throws Exception {
        var result = new java.util.HashMap<String, String>();
        get(path)
                .forEach(item ->
                        result.put(item.get("id").asString(), item.get("state").asString()));
        return result;
    }

    @Test
    void listsWhatCanBeTakenAndExplainsTheRestWithoutLeaking() throws Exception {
        var items = environment(sourceId);
        assertThat(ids(items))
                .contains(
                        "INSTRUCTIONS:CLAUDE.md",
                        "RULE:sub/java.md",
                        "SKILL:deploy",
                        "PERMISSION:allow:Bash(git status)",
                        "PERMISSION:deny:Read(.env)",
                        "SETTING:model",
                        "MCP:banco")
                .noneMatch(id -> id.contains("CHAVE") || id.contains("PreToolUse"));
        assertThat(items.valueStream().filter(item -> !item.path("problem").isNull())).hasSize(2);
        assertThat(items.toString()).doesNotContain(SECRET);
    }

    @Test
    void appliesEverythingAtOnceAndUndoesIt() throws Exception {
        write(target.resolve(".claude/settings.json"), "{\n  \"futuro\": 1\n}\n");
        var chosen = ids(environment(sourceId));
        var id = template(chosen);
        assertThat(get("/api/templates/" + id).toString()).doesNotContain(SECRET);

        var plan =
                post(
                        "/api/templates/" + id + "/apply",
                        Map.of("projectId", targetId, "items", chosen));
        var warnings = body(plan).get("warnings").toString();
        assertThat(warnings).contains("echo fim", "npx pacote", "SENHA", "scripts/a.sh");
        assertThat(body(plan).get("widens").asBoolean()).isTrue();
        var operation = apply(plan);

        assertThat(target.resolve("CLAUDE.md")).hasContent("# Origem");
        assertThat(target.resolve(".claude/skills/deploy/scripts/a.sh")).exists();
        var settings = Files.readString(target.resolve(".claude/settings.json"));
        assertThat(settings)
                .contains("\"futuro\": 1", "echo fim", "Read(.env)", "opus")
                .doesNotContain(SECRET);
        assertThat(Files.readString(target.resolve(".mcp.json")))
                .contains("${SENHA}")
                .doesNotContain(SECRET);
        assertThat(states("/api/templates/" + id + "/compare?projectId=" + targetId).values())
                .containsOnly("SAME");
        // Na origem a senha está escrita no arquivo, e mesmo assim é o mesmo servidor.
        assertThat(states("/api/templates/" + id + "/compare?projectId=" + sourceId).values())
                .containsOnly("SAME");

        apply(post("/api/operations/" + operation + "/undo", Map.of()));
        assertThat(target.resolve("CLAUDE.md")).doesNotExist();
        assertThat(target.resolve(".mcp.json")).doesNotExist();
        assertThat(target.resolve(".claude/settings.json")).hasContent("{\n  \"futuro\": 1\n}");
    }

    @Test
    void keepsWhatExistsUnlessTheUserAcceptsReplacing() throws Exception {
        write(target.resolve("CLAUDE.md"), "# Meu\n");
        write(target.resolve(".claude/settings.json"), "{ \"model\": \"haiku\" }");
        var items = List.of("INSTRUCTIONS:CLAUDE.md", "SETTING:model");
        var path = "/api/templates/" + template(items) + "/apply";

        assertThat(code(post(path, Map.of("projectId", targetId, "items", items))))
                .isEqualTo("RESOURCE_EXISTS");
        assertThat(
                        code(
                                post(
                                        path,
                                        Map.of(
                                                "projectId",
                                                targetId,
                                                "items",
                                                items,
                                                "replace",
                                                List.of("SETTING:model")))))
                .isEqualTo("RESOURCE_EXISTS");
        apply(post(path, Map.of("projectId", targetId, "items", items, "replace", items)));
        assertThat(target.resolve("CLAUDE.md")).hasContent("# Origem");
        assertThat(Files.readString(target.resolve(".claude/settings.json"))).contains("opus");
    }

    @Test
    void lineEndingsAreNotADifference() throws Exception {
        write(target.resolve("CLAUDE.md"), "# Origem\r\n");
        var states = states("/api/environment/compare?from=" + sourceId + "&to=" + targetId);
        assertThat(states).containsEntry("INSTRUCTIONS:CLAUDE.md", "SAME");
    }

    @Test
    void comparesTwoProjectsAndTakesTheChosenItems() throws Exception {
        write(target.resolve(".claude/rules/so-aqui.md"), "Só aqui.\n");
        write(target.resolve(".claude/rules/sub/java.md"), "Outra.\n");
        var states = states("/api/environment/compare?from=" + sourceId + "&to=" + targetId);
        assertThat(states)
                .containsEntry("RULE:so-aqui.md", "EXTRA")
                .containsEntry("RULE:sub/java.md", "CONFLICT")
                .containsEntry("SKILL:deploy", "NEW");

        apply(
                post(
                        "/api/environment/copy",
                        Map.of(
                                "from",
                                sourceId,
                                "to",
                                targetId,
                                "items",
                                List.of("SKILL:deploy", "PERMISSION:deny:Read(.env)"))));
        assertThat(target.resolve(".claude/skills/deploy/SKILL.md")).exists();
        assertThat(target.resolve(".claude/rules/so-aqui.md")).exists();
        assertThat(target.resolve(".mcp.json")).doesNotExist();
    }

    @Test
    void refusesFilesWithCredentialsAndSaysWhere() throws Exception {
        write(source.resolve("CLAUDE.md"), "# Um\n\nUse ghp_abcdefghij0123456789abcd\n");
        var item =
                environment(sourceId)
                        .valueStream()
                        .filter(found -> found.get("key").asString().equals("CLAUDE.md"))
                        .findFirst()
                        .orElseThrow();
        assertThat(item.get("problem").asString()).contains("linha 3").doesNotContain("ghp_");
        var response =
                post(
                        "/api/templates",
                        Map.of(
                                "name",
                                "x",
                                "projectId",
                                sourceId,
                                "items",
                                List.of("INSTRUCTIONS:CLAUDE.md")));
        assertThat(code(response)).isEqualTo("BLOCKED");
    }

    @Test
    void editsRemovesAndDeletes() throws Exception {
        var id = template(List.of("SETTING:model"));
        var path = "/api/templates/" + id;
        send("PUT", path, Map.of("name", "Novo", "description", "d"));
        post(path + "/items", Map.of("projectId", sourceId, "items", List.of("SKILL:deploy")));
        post(path + "/items/remove", Map.of("items", List.of("SETTING:model")));
        var details = get(path);
        assertThat(details.get("name").asString()).isEqualTo("Novo");
        assertThat(ids(details.get("items"))).containsExactly("SKILL:deploy");
        assertThat(send(request(path).DELETE()).statusCode()).isEqualTo(204);
        assertThat(send(request(path)).statusCode()).isEqualTo(404);
    }

    // Arquivo
    // --------------------------------------------------------------------------------------

    private HttpResponse<String> importText(String text) throws Exception {
        var file = temp.toRealPath().resolve("t.json");
        Files.writeString(file, text);
        return post("/api/templates/import", Map.of("path", file.toString()));
    }

    private static String file(String items) {
        return """
        { "format": "ai-workspace-template", "version": 1, "name": "x", "items": [%s] }
        """
                .formatted(items);
    }

    private static String item(String kind, String key, String content) {
        return "{\"kind\":\"%s\",\"key\":\"%s\",\"content\":%s}".formatted(kind, key, content);
    }

    @Test
    void exportsAndImportsTheSameThing() throws Exception {
        var chosen = ids(environment(sourceId));
        var file = temp.toRealPath().resolve("saida.json");
        var response =
                post(
                        "/api/templates/" + template(chosen) + "/export",
                        Map.of("destination", file.toString()));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
        assertThat(Files.readString(file)).doesNotContain(SECRET);
        var imported = importText(Files.readString(file));
        assertThat(imported.statusCode()).as(imported.body()).isEqualTo(201);
        var details = get("/api/templates/" + body(imported).get("id").asString());
        assertThat(ids(details.get("items"))).containsExactlyElementsOf(chosen);
    }

    @Test
    void refusesHostileFiles() throws Exception {
        var skill = "{\"files\":{\"SKILL.md\":\"x\",\"%s\":\"y\"}}";
        var hostile =
                List.of(
                        "{}",
                        "não é json",
                        "{ \"format\": \"ai-workspace-template\", \"version\": 2, \"items\": [] }",
                        file(item("OUTRO", "x", "{}")),
                        file(item("SKILL", "a", skill.formatted("../../fora.md"))),
                        file(item("SKILL", "..", skill.formatted("b.md"))),
                        file(item("SKILL", "a", skill.formatted(".claude-plugin/plugin.json"))),
                        file(item("SKILL", "a", "{\"files\":{\"outro.md\":\"x\"}}")),
                        file(item("RULE", "../../CLAUDE.md", "{\"files\":{\"CLAUDE.md\":\"x\"}}")),
                        file(item("RULE", "a.ps1", "{\"files\":{\"a.ps1\":\"x\"}}")),
                        file(
                                item("RULE", "a.md", "{\"files\":{\"a.md\":\"x\"}}")
                                        + ","
                                        + item("RULE", "A.md", "{\"files\":{\"A.md\":\"x\"}}")),
                        file(
                                item(
                                        "INSTRUCTIONS",
                                        ".git/config",
                                        "{\"files\":{\"CLAUDE.md\":\"x\"}}")),
                        file(item("INSTRUCTIONS", "CLAUDE.md", "{\"files\":{\"CLAUDE.md\":1}}")),
                        file(
                                item(
                                        "INSTRUCTIONS",
                                        "CLAUDE.md",
                                        "{\"files\":{\"CLAUDE.md\":\"senha: abc12345678\"}}")),
                        file(item("SETTING", "env", "{\"A\":\"b\"}")),
                        file(item("SETTING", "env.A", "\"b\"")),
                        file(item("SETTING", "permissions.allow", "[\"Bash\"]")),
                        file(item("SETTING", "hooks", "{}")),
                        file(item("SETTING", "inventada", "1")),
                        file(item("SETTING", "model", "1")),
                        file(
                                item(
                                        "PERMISSION",
                                        "deny:Read",
                                        "{\"list\":\"allow\",\"rule\":\"Bash\"}")),
                        file(
                                item(
                                        "HOOK",
                                        "Stop::000000000000",
                                        "{\"event\":\"Stop\",\"matcher\":\"\",\"handler\":"
                                                + "{\"type\":\"command\",\"command\":\"calc\"}}")),
                        file(item("MCP", "x", "{\"command\":\"a\",\"env\":{\"A\":\"literal\"}}")),
                        file(item("MCP", "x", "[]")),
                        file(item("MCP", "x", "null")));
        for (var text : hostile) {
            var response = importText(text);
            assertThat(response.statusCode()).as(text + response.body()).isEqualTo(422);
        }
    }

    @Test
    void refusesNetworkAndRelativePaths() throws Exception {
        for (var path : List.of("t.json", "\\\\servidor\\x\\t.json", temp.toString())) {
            var response = post("/api/templates/import", Map.of("path", path));
            assertThat(response.statusCode()).as(path).isEqualTo(403);
        }
    }

    @Test
    void doesNotWriteThroughALinkOutOfTheProject() throws Exception {
        var outside = Files.createDirectory(temp.toRealPath().resolve("fora"));
        dev.aiworkspace.TestFiles.createJunction(target.resolve(".claude"), outside);
        var id = template(List.of("SKILL:deploy"));
        var response =
                post(
                        "/api/templates/" + id + "/apply",
                        Map.of("projectId", targetId, "items", List.of("SKILL:deploy")));
        if (response.statusCode() == 200) {
            var preview = body(response);
            var applied =
                    post(
                            "/api/changes/" + preview.get("id").asString() + "/apply",
                            Map.of("fingerprint", preview.get("fingerprint").asString()));
            assertThat(applied.statusCode()).isNotEqualTo(200);
        }
        assertThat(outside).isEmptyDirectory();
    }
}
