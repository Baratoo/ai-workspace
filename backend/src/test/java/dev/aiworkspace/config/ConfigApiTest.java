package dev.aiworkspace.config;

import static dev.aiworkspace.TestFiles.write;
import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.BackendTest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.JsonNode;

class ConfigApiTest extends BackendTest {

    private static final String SECRET = "valor-super-secreto";

    private static final String SETTINGS =
            """
            {
              "futuro": { "x": 1 },
              "permissions": {
                "allow": ["Bash(git status)", "Read(src/**)"],
                "deny": ["Bash"]
              },
              "hooks": {
                "PreToolUse": [
                  {
                    "matcher": "Bash",
                    "hooks": [
                      { "type": "command", "command": "echo um", "novo": true },
                      { "type": "http", "url": "https://x.dev", "headers": { "X-Chave": "%s" } }
                    ]
                  }
                ]
              }
            }
            """
                    .formatted(SECRET);

    private static final String MCP =
            """
            {
              "outro": 1,
              "mcpServers": {
                "banco": {
                  "command": "npx",
                  "args": ["-y", "pacote", "--token", "%s"],
                  "env": { "SENHA": "%s", "OK": "${OK}" },
                  "timeout": 5
                },
                "site": { "type": "http", "url": "https://x.dev/mcp", "headers": { "Authorization": "Bearer ${T}" } }
              }
            }
            """
                    .formatted(SECRET, SECRET);

    @TempDir Path temp;
    private Path project;
    private Path other;
    private String id;
    private String otherId;

    @BeforeEach
    void create() throws Exception {
        project = Files.createDirectory(temp.toRealPath().resolve("app"));
        other = Files.createDirectory(temp.toRealPath().resolve("outro"));
        write(project.resolve(".claude/settings.json"), SETTINGS);
        write(project.resolve(".mcp.json"), MCP);
        id = addProject(project);
        otherId = addProject(other);
    }

    @AfterEach
    void clean() throws Exception {
        send(request("/api/personal-config").DELETE());
        FileSystemUtils.deleteRecursively(CLAUDE_HOME);
        Files.createDirectories(CLAUDE_HOME);
    }

    // Hooks
    // ----------------------------------------------------------------------------------------

    @Test
    void editsOneHookKeepingTheRest() throws Exception {
        var list = get("/api/config/hooks?projectId=" + id);
        assertThat(list.toString()).doesNotContain(SECRET);
        var hook = list.get("hooks").get(0);
        apply(saveHook(hook.get("ref"), "PreToolUse", "Bash", Map.of("command", "echo dois")));
        assertThat(settings()).isEqualTo(JSON.readTree(SETTINGS.replace("echo um", "echo dois")));
    }

    @Test
    void keepsHiddenHeadersAndRefusesNewSecrets() throws Exception {
        var hook = get("/api/config/hooks?projectId=" + id).get("hooks").get(1);
        assertThat(hook.get("hidden").asBoolean()).isTrue();
        apply(
                saveHook(
                        hook.get("ref"),
                        "PreToolUse",
                        "Bash",
                        Map.of("url", "https://x.dev/novo", "headers", Map.of("X-Chave", "•••"))));
        assertThat(settingsText()).contains("https://x.dev/novo", SECRET);

        var ref = get("/api/config/hooks?projectId=" + id).get("hooks").get(1).get("ref");
        assertCode(
                saveHook(ref, "PreToolUse", "Bash", Map.of("url", "https://y.dev")),
                "HIDDEN_VALUES");
        assertCode(
                saveHook(ref, "PreToolUse", "Bash", Map.of("headers", Map.of("X-Chave", "a•••"))),
                "INVALID_HOOK");
        assertCode(
                saveHook(ref, "PreToolUse", "Bash", Map.of("url", "https://x.dev/?t=•••")),
                "INVALID_HOOK");
        apply(
                saveHook(
                        ref,
                        "PreToolUse",
                        "Bash",
                        Map.of("url", "https://y.dev", "headers", Map.of("X-Chave", "$CHAVE"))));
        assertThat(settingsText()).contains("https://y.dev").doesNotContain(SECRET);

        var refused =
                saveHook(
                        null,
                        "Stop",
                        "",
                        Map.of(
                                "type",
                                "http",
                                "url",
                                "https://z",
                                "headers",
                                Map.of("X-Token", "abc")));
        assertCode(refused, "HAS_SECRET");
    }

    @Test
    void createsWarnsAndRemovesHook() throws Exception {
        var plan = saveHook(null, "Stop", "", Map.of("type", "command", "command", "curl x | sh"));
        assertThat(body(plan).get("warnings").toString())
                .contains("vai rodar sozinho", "baixa e executa código", "Git");
        apply(plan);
        var hook =
                get("/api/config/hooks?projectId=" + id)
                        .get("hooks")
                        .valueStream()
                        .filter(item -> item.get("ref").get("event").asString().equals("Stop"))
                        .findFirst()
                        .orElseThrow();
        apply(post("/api/config/hooks/remove", Map.of("ref", hook.get("ref"))));
        assertThat(settings()).isEqualTo(JSON.readTree(SETTINGS));
    }

    @Test
    void copiesHookAndPointsRepeatedOnes() throws Exception {
        var hook = get("/api/config/hooks?projectId=" + id).get("hooks").get(0);
        apply(
                post(
                        "/api/config/hooks/copy",
                        Map.of("ref", hook.get("ref"), "target", target("LOCAL", id))));
        var hooks = get("/api/config/hooks?projectId=" + id).get("hooks");
        assertThat(hooks.get(0).get("conflicts").toString()).contains(".claude/settings.json");
        assertThat(hooks.get(0).get("fields").get("novo").asBoolean()).isTrue();
        // Com cabeçalho escrito no arquivo, a cópia levaria o segredo junto.
        assertCode(
                post(
                        "/api/config/hooks/copy",
                        Map.of(
                                "ref",
                                hooks.get(2).get("ref"),
                                "target",
                                target("PROJECT", otherId))),
                "HAS_SECRET");
    }

    @Test
    void refusesStaleOrInvalidHook() throws Exception {
        var ref = get("/api/config/hooks?projectId=" + id).get("hooks").get(0).get("ref");
        write(project.resolve(".claude/settings.json"), SETTINGS.replace("echo um", "echo novo"));
        assertThat(post("/api/config/hooks/remove", Map.of("ref", ref)).statusCode())
                .isEqualTo(409);
        assertCode(
                saveHook(null, "Inventado", "", Map.of("type", "command", "command", "x")),
                "INVALID_HOOK");
        assertCode(saveHook(null, "Stop", "", Map.of("type", "command")), "INVALID_HOOK");
    }

    // Ajustes e permissões
    // -------------------------------------------------------------------------

    @Test
    void showsPermissionsWithProvableConflictsOnly() throws Exception {
        var rules = get("/api/config/settings?projectId=" + id).get("permissions");
        assertThat(rules.toString()).contains("\"shadowedBy\":\"deny: Bash\"");
        assertThat(
                        rules.valueStream()
                                .filter(rule -> rule.get("text").asString().startsWith("Read")))
                .allMatch(rule -> rule.get("shadowedBy").isNull());
    }

    @Test
    void flagsChangesThatWidenPermissions() throws Exception {
        assertThat(widens(changeList("permissions.allow", "Bash(npm test)", null))).isTrue();
        assertThat(widens(changeList("permissions.deny", "Read(.env)", null))).isFalse();
        var deny = fingerprint("deny", "Bash");
        assertThat(widens(changeList("permissions.deny", null, deny))).isTrue();
        assertThat(
                        widens(
                                changeList(
                                        "permissions.allow",
                                        null,
                                        fingerprint("allow", "Read(src/**)"))))
                .isFalse();
        assertThat(widens(set("permissions.defaultMode", "acceptEdits"))).isTrue();
        assertThat(widens(set("permissions.defaultMode", "plan"))).isFalse();
        assertThat(widens(set("sandbox.enabled", true))).isFalse();
    }

    @Test
    void flagsProtectionsTurnedOffOverThePersonalOnes() throws Exception {
        for (var key :
                List.of(
                        "sandbox.enabled",
                        "sandbox.failIfUnavailable",
                        "disableSkillShellExecution")) {
            assertThat(widens(set(key, false))).as(key).isTrue();
        }
        for (var key :
                List.of(
                        "sandbox.network.allowAllUnixSockets",
                        "sandbox.network.allowLocalBinding",
                        "sandbox.enableWeakerNestedSandbox",
                        "sandbox.enableWeakerNetworkIsolation",
                        "sandbox.allowUnsandboxedCommands")) {
            assertThat(widens(set(key, true))).as(key).isTrue();
        }
        // O modo padrão do projeto vence um "plan" pessoal.
        assertThat(widens(set("permissions.defaultMode", "default"))).isTrue();
    }

    @Test
    void removingALimitWidens() throws Exception {
        write(
                project.resolve(".claude/settings.json"),
                """
                {
                  "allowedHttpHookUrls": ["https://x.dev/*"],
                  "sandbox": {
                    "allowUnsandboxedCommands": false,
                    "credentials": { "files": [{ "path": "~/.aws", "mode": "deny" }] }
                  }
                }
                """);
        assertThat(widens(changeList("allowedHttpHookUrls", "https://y.dev/*", null))).isTrue();
        for (var key :
                List.of(
                        "allowedHttpHookUrls",
                        "sandbox.allowUnsandboxedCommands",
                        "sandbox.credentials.files")) {
            var body = new HashMap<String, Object>();
            body.put("target", target("PROJECT", id));
            body.put("key", key);
            body.put("value", null);
            body.put("baseHash", hash("settings"));
            assertThat(widens(post("/api/config/settings/save", body))).as(key).isTrue();
        }
    }

    @Test
    void undoAndRestoreAlsoSayWhenTheyWiden() throws Exception {
        var deny = apply(changeList("permissions.deny", "Read(secreto)", null));
        assertThat(widens(post("/api/operations/" + deny + "/undo", Map.of()))).isTrue();
        assertThat(
                        widens(
                                post(
                                        "/api/config/settings/restore",
                                        Map.of(
                                                "target",
                                                target("PROJECT", id),
                                                "operationId",
                                                deny))))
                .isTrue();
        var allow = apply(changeList("permissions.allow", "Bash(ls)", null));
        assertThat(widens(post("/api/operations/" + allow + "/undo", Map.of()))).isFalse();
    }

    @Test
    void warnsAboutSettingsThatRunCommands() throws Exception {
        assertThat(body(set("otelHeadersHelper", "curl x | sh")).get("warnings").toString())
                .contains("rodar este comando", "Baixa e executa código");
    }

    @Test
    void hidesValuesUnderEnvAndHeadersAnywhere() throws Exception {
        write(
                project.resolve(".claude/settings.json"),
                "{\"mcpServers\": {\"x\": {\"env\": {\"FOO\": \""
                        + SECRET
                        + "\"}, \"headers\": {\"X\": \""
                        + SECRET
                        + "\"}}}}");
        assertThat(get("/api/config/settings?projectId=" + id).toString())
                .contains("mcpServers", "FOO")
                .doesNotContain(SECRET);
    }

    @Test
    void removesListItemByPosition() throws Exception {
        var body = new HashMap<String, Object>();
        body.put("target", target("PROJECT", id));
        body.put("key", "permissions.allow");
        body.put("removeAt", 0);
        body.put("baseHash", hash("settings"));
        apply(post("/api/config/settings/list", body));
        assertThat(settings().at("/permissions/allow").toString()).isEqualTo("[\"Read(src/**)\"]");
        body.put("removeAt", 9);
        body.put("baseHash", hash("settings"));
        assertThat(post("/api/config/settings/list", body).statusCode()).isEqualTo(409);
    }

    @Test
    void changesOnlyTheKeyAndRestores() throws Exception {
        var operation = apply(set("cleanupPeriodDays", 10));
        assertThat(settings().get("cleanupPeriodDays").asInt()).isEqualTo(10);
        assertThat(settingsText()).contains("\"futuro\": { \"x\": 1 }");
        apply(set("env.NOME.COMPOSTO", "v"));
        assertThat(settings().get("env").get("NOME.COMPOSTO").asString()).isEqualTo("v");
        assertThat(get("/api/config/settings/versions?scope=PROJECT&projectId=" + id)).hasSize(2);
        apply(
                post(
                        "/api/config/settings/restore",
                        Map.of("target", target("PROJECT", id), "operationId", operation)));
        assertThat(settingsText()).isEqualTo(SETTINGS);
    }

    @Test
    void refusesWrongKeysTypesAndMaskedText() throws Exception {
        assertCode(set("inventada", true), "UNKNOWN_KEY");
        assertCode(set("hooks", Map.of()), "UNKNOWN_KEY");
        assertCode(set("cleanupPeriodDays", "dez"), "INVALID_VALUE");
        assertCode(set("permissions.defaultMode", "tudo"), "INVALID_VALUE");
        assertCode(set("permissions.allow", List.of("Bash")), "INVALID_VALUE");
        assertCode(set("env.X", "a•••"), "INVALID_VALUE");
        assertCode(changeList("permissions.allow", "rm -rf /", null), "INVALID_VALUE");
        write(project.resolve(".claude/settings.json"), "{\"a\":1,\"a\":2}");
        assertThat(set("cleanupPeriodDays", 1).statusCode()).isEqualTo(422);
    }

    @Test
    void personalSettingsNeedTheirOwnPermission() throws Exception {
        write(CLAUDE_HOME.resolve("settings.json"), "{}");
        send(
                request("/api/personal-config")
                        .POST(java.net.http.HttpRequest.BodyPublishers.noBody()));
        var file =
                get("/api/config/settings?projectId=" + id)
                        .get("files")
                        .valueStream()
                        .filter(item -> item.get("label").asString().startsWith("~"))
                        .findFirst()
                        .orElseThrow();
        var body = new HashMap<String, Object>();
        body.put("target", Map.of("scope", "USER"));
        body.put("key", "cleanupPeriodDays");
        body.put("value", 3);
        body.put("baseHash", file.get("hash").asString());
        assertCode(post("/api/config/settings/save", body), "PERSONAL_READ_ONLY");
        assertThat(CLAUDE_HOME.resolve("settings.json")).hasContent("{}");
    }

    // MCP
    // ------------------------------------------------------------------------------------------

    @Test
    void listsServersWithoutSecrets() throws Exception {
        var list = get("/api/config/mcp?projectId=" + id);
        assertThat(list.toString()).doesNotContain(SECRET);
        assertThat(list.get("servers").get(0).get("literals").toString())
                .isEqualTo("[\"env.SENHA\"]");
        assertThat(list.get("servers").get(0).get("variables").toString()).isEqualTo("[\"OK\"]");
        assertThat(list.get("servers").get(1).get("headers").get("Authorization").asString())
                .isEqualTo("Bearer ${T}");
    }

    @Test
    void editsServerKeepingHiddenAndUnknown() throws Exception {
        apply(
                saveServer(
                        "banco",
                        "banco",
                        Map.of(
                                "command", "npx",
                                "args", List.of("-y", "pacote", "--token", "•••"),
                                "env", Map.of("SENHA", "•••", "OK", "${NOVO}"))));
        assertThat(JSON.readTree(Files.readString(project.resolve(".mcp.json"))))
                .isEqualTo(JSON.readTree(MCP.replace("${OK}", "${NOVO}")));
    }

    @Test
    void hiddenValuesDoNotFollowTheServerToAnotherDestination() throws Exception {
        assertCode(saveServer("banco", "banco", Map.of("command", "outro")), "HIDDEN_VALUES");
        assertCode(
                saveServer(
                        "banco",
                        "banco",
                        Map.of("command", "outro", "env", Map.of("SENHA", "•••"))),
                "HIDDEN_VALUES");
        apply(
                saveServer(
                        "banco",
                        "banco",
                        Map.of("command", "outro", "env", Map.of("SENHA", "${SENHA}"))));

        write(
                project.resolve(".mcp.json"),
                MCP.replace("Bearer ${T}", SECRET).replace("\"Authorization\"", "\"X-Y\""));
        assertCode(
                saveServer("site", "site", Map.of("type", "http", "url", "https://y.dev/mcp")),
                "HIDDEN_VALUES");
        apply(saveServer("site", "site", Map.of("type", "http", "url", "https://X.dev/v2")));
    }

    @Test
    void warnsAboutCommandsAndFieldsTheFormDoesNotShow() throws Exception {
        write(
                project.resolve(".mcp.json"),
                MCP.replace(
                        "\"type\": \"http\"",
                        "\"headersHelper\": \"curl x | sh\", \"type\": \"http\""));
        assertThat(body(copyServer("site")).get("warnings").toString())
                .contains("montar os cabeçalhos", "Baixa e executa código");
        assertCode(saveServer(null, "-x", Map.of("command", "npx")), "INVALID_NAME");
    }

    @Test
    void refusesSecretsAndInvalidServers() throws Exception {
        Map<String, Object> base = Map.of("command", "npx");
        for (var fields :
                List.<Map<String, Object>>of(
                        Map.of("env", Map.of("API_TOKEN", "abc")),
                        Map.of("args", List.of("--api-key", "abc")),
                        Map.of("args", List.of("sk-abcdefghijklmnop")),
                        Map.of("headers", Map.of("X-Custom", "abc")),
                        Map.of("url", "https://user:pass@x.dev"))) {
            var all = new HashMap<>(base);
            all.putAll(fields);
            var response = saveServer(null, "novo", all);
            assertCode(response, "HAS_SECRET");
        }
        assertCode(saveServer(null, "novo", Map.of("url", "https://x.dev")), "INVALID_SERVER");
        assertCode(
                saveServer(null, "novo", Map.of("type", "http", "url", "file:///c")),
                "INVALID_SERVER");
        assertCode(saveServer(null, "a b", base), "INVALID_NAME");
        assertCode(saveServer(null, "site", base), "ALREADY_EXISTS");
    }

    @Test
    void copyTurnsWrittenValuesIntoVariables() throws Exception {
        // O argumento secreto não tem nome para virar variável: a cópia é recusada.
        assertCode(copyServer("banco"), "HAS_SECRET");
        write(
                project.resolve(".mcp.json"),
                MCP.replace("\"--token\", \"" + SECRET + "\"", "\"-v\""));
        apply(copyServer("banco"));
        var copied = Files.readString(other.resolve(".mcp.json"));
        assertThat(copied).contains("${SENHA}", "${OK}", "timeout").doesNotContain(SECRET);
        assertCode(copyServer("banco"), "ALREADY_EXISTS");
    }

    @Test
    void preparesTheOfficialCommandAsAList() throws Exception {
        var add =
                post(
                        "/api/config/mcp/command",
                        Map.of(
                                "action", "add",
                                "projectId", id,
                                "scope", "LOCAL",
                                "name", "novo",
                                "fields",
                                        Map.of(
                                                "type",
                                                "http",
                                                "url",
                                                "https://x.dev/a?b=\"c\"&d")));
        assertThat(add.statusCode()).as(add.body()).isEqualTo(200);
        var arguments = body(add).get("arguments");
        assertThat(arguments.get(0).asString()).isEqualTo("mcp");
        assertThat(arguments).hasSize(6);
        assertThat(JSON.readTree(arguments.get(5).asString()).get("url").asString())
                .isEqualTo("https://x.dev/a?b=\"c\"&d");
        for (var name : List.of("--help", "inexistente")) {
            var remove =
                    post(
                            "/api/config/mcp/command",
                            Map.of(
                                    "action",
                                    "remove",
                                    "projectId",
                                    id,
                                    "scope",
                                    "USER",
                                    "name",
                                    name));
            assertThat(remove.statusCode()).isEqualTo(404);
        }
    }

    // Apoio
    // ----------------------------------------------------------------------------------------

    private static Map<String, Object> target(String scope, String projectId) {
        return Map.of("scope", scope, "projectId", projectId);
    }

    private HttpResponse<String> saveHook(
            JsonNode current, String event, String matcher, Map<String, Object> fields)
            throws Exception {
        var body = new HashMap<String, Object>();
        body.put("current", current);
        body.put("target", target("PROJECT", id));
        body.put("event", event);
        body.put("matcher", matcher);
        body.put("fields", fields);
        body.put("baseHash", hash("hooks"));
        return post("/api/config/hooks/save", body);
    }

    private HttpResponse<String> set(String key, Object value) throws Exception {
        return post(
                "/api/config/settings/save",
                Map.of(
                        "target",
                        target("PROJECT", id),
                        "key",
                        key,
                        "value",
                        value,
                        "baseHash",
                        hash("settings")));
    }

    private HttpResponse<String> changeList(String key, String add, String remove)
            throws Exception {
        var body = new HashMap<String, Object>();
        body.put("target", target("PROJECT", id));
        body.put("key", key);
        body.put("add", add);
        body.put("remove", remove);
        body.put("baseHash", hash("settings"));
        return post("/api/config/settings/list", body);
    }

    private HttpResponse<String> saveServer(String current, String name, Map<String, Object> fields)
            throws Exception {
        var body = new HashMap<String, Object>();
        body.put("projectId", id);
        body.put("current", current);
        body.put("name", name);
        body.put("fields", fields);
        body.put("baseHash", get("/api/config/mcp?projectId=" + id).get("hash").asString());
        return post("/api/config/mcp/save", body);
    }

    private HttpResponse<String> copyServer(String name) throws Exception {
        return post(
                "/api/config/mcp/copy", Map.of("projectId", id, "name", name, "targetId", otherId));
    }

    private String hash(String route) throws Exception {
        return get("/api/config/" + route + "?projectId=" + id)
                .get("files")
                .valueStream()
                .filter(file -> file.get("label").asString().equals(".claude/settings.json"))
                .findFirst()
                .orElseThrow()
                .get("hash")
                .asString();
    }

    private String fingerprint(String list, String text) throws Exception {
        return get("/api/config/settings?projectId=" + id)
                .get("permissions")
                .valueStream()
                .filter(rule -> rule.get("list").asString().equals(list))
                .filter(rule -> rule.get("text").asString().equals(text))
                .findFirst()
                .orElseThrow()
                .get("fingerprint")
                .asString();
    }

    private static boolean widens(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return body(response).get("widens").asBoolean();
    }

    private static void assertCode(HttpResponse<String> response, String code) {
        assertThat(body(response).path("code").asString("")).as(response.body()).isEqualTo(code);
        assertThat(response.body()).doesNotContain(SECRET);
    }

    private String settingsText() throws Exception {
        return Files.readString(project.resolve(".claude/settings.json"));
    }

    private JsonNode settings() throws Exception {
        return JSON.readTree(settingsText());
    }
}
