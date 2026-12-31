package dev.aiworkspace.claude;

import static dev.aiworkspace.TestFiles.write;
import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.BackendTest;
import dev.aiworkspace.TestFiles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.JsonNode;

class InventoryApiTest extends BackendTest {

    private static final String SECRET = "SEGREDO-de-teste-9f8e7d";

    @TempDir Path temp;
    private Path project;

    @BeforeEach
    void createProject() throws Exception {
        project = Files.createDirectory(temp.toRealPath().resolve("app"));
    }

    @AfterEach
    void cleanSharedFolders() throws Exception {
        send(request("/api/personal-config").DELETE());
        for (var folder : List.of(CLAUDE_HOME, MANAGED)) {
            FileSystemUtils.deleteRecursively(folder);
            Files.createDirectories(folder);
        }
    }

    @Test
    void personalConfigurationIsReadOnlyAfterConsent() throws Exception {
        write(CLAUDE_HOME.resolve("settings.json"), "{\"model\":\"opus\"}");
        write(project.resolve(".claude/settings.json"), "{\"model\":\"sonnet\"}");
        var id = addProject(project);

        var before = inventory(id);
        assertThat(before.get("personalIncluded").asBoolean()).isFalse();
        assertThat(states(before, "SETTING")).containsExactly("model PROJECT ACTIVE");

        allowPersonal();
        assertThat(states(inventory(id), "SETTING"))
                .containsExactly("model PROJECT ACTIVE", "model USER OVERRIDDEN");
    }

    @Test
    void neverExposesSecrets() throws Exception {
        write(
                project.resolve(".claude/settings.json"),
                """
                {"env": {"API_TOKEN": "%1$s", "MODO": "%1$s"},
                 "apiKeyHelper": "echo %1$s",
                 "permissions": {"allow": ["Bash(curl -H 'Authorization: Bearer %1$s' *)"]},
                 "novaChave": {"password": "%1$s"},
                 "hooks": {"Stop": [{"hooks": [
                   {"type": "command", "command": "notify --token %1$s"},
                   {"type": "http", "url": "https://hooks.example.com/%1$s"}]}]}}
                """
                        .formatted(SECRET));
        write(
                project.resolve(".mcp.json"),
                """
                {"mcpServers": {
                  "banco": {"command": "npx", "args": ["--password", "%1$s"], "env": {"DB": "%1$s"}},
                  "web": {"type": "http", "url": "https://u:%1$s@mcp.example.com/%1$s?k=%1$s",
                          "headers": {"X-Chave": "%1$s"}}}}
                """
                        .formatted(SECRET));
        write(
                CLAUDE_HOME.resolve(".claude.json"),
                """
                {"oauthAccount": {"emailAddress": "%1$s"}, "mcpServers":
                  {"pessoal": {"command": "x", "env": {"T": "%1$s"}}},
                 "projects": {"%2$s": {"history": ["%1$s"], "mcpServers": {"banco": {"command": "y"}}},
                              "C:/outro": {"mcpServers": {"alheio": {"command": "z"}}}}}
                """
                        .formatted(SECRET, project.toString().replace('\\', '/')));
        write(project.resolve(".claude/settings.local.json"), "{\"model\": \"" + SECRET + "\",, }");
        allowPersonal();

        var inventory = inventory(addProject(project));

        assertThat(inventory.toString())
                .doesNotContain(SECRET)
                .contains("API_TOKEN", "X-Chave", "hooks.example.com", "mcp.example.com");
        assertThat(states(inventory, "MCP"))
                .containsExactlyInAnyOrder(
                        "banco LOCAL ACTIVE",
                        "banco PROJECT OVERRIDDEN",
                        "web PROJECT ACTIVE",
                        "pessoal USER ACTIVE");
        assertThat(inventory.at("/problems/0/message").asString())
                .isEqualTo("JSON inválido na linha 1.");
        assertThat(Files.readString(Path.of("target/test-backend.log"))).doesNotContain(SECRET);
    }

    @Test
    void agentsFileOnlyCountsWithoutProjectInstructions() throws Exception {
        write(project.resolve("AGENTS.md"), "a");
        write(CLAUDE_HOME.resolve("CLAUDE.md"), "pessoal");
        allowPersonal();
        var id = addProject(project);
        assertThat(states(inventory(id), "INSTRUCTIONS"))
                .containsExactly("~/.claude/CLAUDE.md USER COMBINED", "AGENTS.md PROJECT COMBINED");

        write(project.resolve("CLAUDE.local.md"), "local");
        assertThat(states(inventory(id), "INSTRUCTIONS"))
                .containsExactly(
                        "~/.claude/CLAUDE.md USER COMBINED",
                        "CLAUDE.local.md LOCAL COMBINED",
                        "AGENTS.md PROJECT IGNORED");
    }

    @Test
    void readsInstructionsAboveTheProjectOnlyInsideTheAuthorizedFolder() throws Exception {
        var root = Files.createDirectory(temp.toRealPath().resolve("raiz"));
        write(temp.resolve("CLAUDE.md"), "fora da autorização");
        write(root.resolve("CLAUDE.md"), "do diretório");
        write(root.resolve("site/CLAUDE.md"), "do projeto");
        var directory =
                body(post("/api/authorized-directories", Map.of("path", root.toString())))
                        .get("id")
                        .asString();
        var added =
                post(
                        "/api/authorized-directories/" + directory + "/projects",
                        Map.of("paths", List.of("site")));

        var items = states(inventory(body(added).get(0).get("id").asString()), "INSTRUCTIONS");

        assertThat(items)
                .containsExactly(
                        root + "/CLAUDE.md PROJECT COMBINED", "CLAUDE.md PROJECT COMBINED");
    }

    @Test
    void skillsAgentsAndCommandsFollowTheirOwnOrder() throws Exception {
        for (var base : List.of(project.resolve(".claude"), CLAUDE_HOME)) {
            write(base.resolve("skills/deploy/SKILL.md"), "---\ndescription: Publica\n---\nx");
            write(base.resolve("agents/revisor.md"), "---\nname: revisor\n---\nx");
        }
        write(project.resolve(".claude/commands/deploy.md"), "antigo");
        write(project.resolve(".claude/commands/front/tela.md"), "antigo");
        write(CLAUDE_HOME.resolve("skills/synced/x/SKILL.md"), "da conta");
        write(project.resolve(".claude/skills/quebrada/SKILL.md"), "---\na: [\n---\nx");
        allowPersonal();

        var inventory = inventory(addProject(project));

        assertThat(states(inventory, "SKILL"))
                .containsExactlyInAnyOrder(
                        "deploy USER ACTIVE",
                        "deploy PROJECT OVERRIDDEN",
                        "quebrada PROJECT ACTIVE");
        assertThat(states(inventory, "AGENT"))
                .containsExactlyInAnyOrder("revisor PROJECT ACTIVE", "revisor USER OVERRIDDEN");
        assertThat(states(inventory, "COMMAND"))
                .containsExactlyInAnyOrder(
                        "deploy PROJECT OVERRIDDEN", "front:tela PROJECT ACTIVE");
        assertThat(inventory.at("/problems/0/file").asString()).contains("quebrada");
    }

    @Test
    void organizationCanRestrictHooksAndMcp() throws Exception {
        write(
                MANAGED.resolve("managed-settings.json"),
                "{\"allowManagedHooksOnly\": true, \"model\": \"opus\"}");
        write(
                MANAGED.resolve("managed-mcp.json"),
                "{\"mcpServers\": {\"oficial\": {\"command\": \"a\"}}}");
        write(project.resolve(".mcp.json"), "{\"mcpServers\": {\"meu\": {\"command\": \"b\"}}}");
        write(
                project.resolve(".claude/settings.json"),
                "{\"model\": \"haiku\", \"hooks\": {\"Stop\": [{\"hooks\":"
                        + " [{\"type\": \"command\", \"command\": \"echo\"}]}]}}");

        var inventory = inventory(addProject(project));

        assertThat(states(inventory, "HOOK")).containsExactly("Stop PROJECT IGNORED");
        assertThat(states(inventory, "MCP"))
                .containsExactly("oficial MANAGED ACTIVE", "meu PROJECT IGNORED");
        assertThat(states(inventory, "SETTING"))
                .contains("model MANAGED ACTIVE", "model PROJECT OVERRIDDEN");
    }

    @Test
    void disableAllHooksTurnsThemOff() throws Exception {
        write(
                project.resolve(".claude/settings.json"),
                "{\"hooks\": {\"Stop\": [{\"hooks\": [{\"type\": \"command\", \"command\": \"e\"}]}]}}");
        write(project.resolve(".claude/settings.local.json"), "{\"disableAllHooks\": true}");
        assertThat(states(inventory(addProject(project)), "HOOK"))
                .containsExactly("Stop PROJECT IGNORED");
    }

    @Test
    void objectsInTwoScopesAreNotGuessed() throws Exception {
        write(project.resolve(".claude/settings.json"), "{\"env\": {\"A\": \"1\"}}");
        var id = addProject(project);
        assertThat(states(inventory(id), "SETTING")).containsExactly("env.A PROJECT ACTIVE");

        write(project.resolve(".claude/settings.local.json"), "{\"env\": {\"B\": \"2\"}}");
        assertThat(states(inventory(id), "SETTING"))
                .containsExactlyInAnyOrder("env.A PROJECT UNVERIFIED", "env.B LOCAL UNVERIFIED");
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void doesNotReadThroughJunctionsThatLeaveTheProject() throws Exception {
        var outside = temp.toRealPath().resolve("fora");
        write(outside.resolve("settings.json"), "{\"model\": \"" + SECRET + "\"}");
        write(outside.resolve("skills/x/SKILL.md"), SECRET);
        TestFiles.createJunction(project.resolve(".claude"), outside);

        var inventory = inventory(addProject(project));

        assertThat(inventory.get("items")).isEmpty();
        assertThat(inventory.get("problems")).isNotEmpty();
        assertThat(inventory.toString()).doesNotContain(SECRET);
    }

    private void allowPersonal() throws Exception {
        assertThat(post("/api/personal-config", Map.of()).statusCode()).isEqualTo(204);
    }

    private JsonNode inventory(String id) throws Exception {
        return get("/api/projects/" + id + "/inventory");
    }

    private static List<String> states(JsonNode inventory, String kind) {
        return inventory
                .get("items")
                .valueStream()
                .filter(item -> item.get("kind").asString().equals(kind))
                .map(item ->
                        item.get("name").asString()
                                + " "
                                + item.get("scope").asString()
                                + " "
                                + item.get("status").asString())
                .toList();
    }
}
