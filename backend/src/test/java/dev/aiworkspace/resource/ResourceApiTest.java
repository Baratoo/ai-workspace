package dev.aiworkspace.resource;

import static dev.aiworkspace.TestFiles.write;
import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.BackendTest;
import dev.aiworkspace.TestFiles;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.JsonNode;

class ResourceApiTest extends BackendTest {

    private static final String AGENT = "---\nname: revisor\ndescription: Revisa\n---\nfaça\n";

    @TempDir Path temp;
    private Path project;
    private Path other;
    private String projectId;
    private String otherId;

    @BeforeEach
    void createProjects() throws Exception {
        project = Files.createDirectory(temp.toRealPath().resolve("app"));
        other = Files.createDirectory(temp.toRealPath().resolve("outro"));
        write(temp.resolve("segredo.txt"), "segredo");
        write(
                project.resolve(".claude/skills/deploy/SKILL.md"),
                "---\ndescription: Publica\nallowed-tools: Bash(git *)\n---\nuse o script");
        write(project.resolve(".claude/skills/deploy/scripts/run.sh"), "echo oi");
        write(project.resolve(".claude/commands/front/tela.md"), "comando !`git status`");
        projectId = addProject(project);
        otherId = addProject(other);
    }

    @AfterEach
    void cleanPersonal() throws Exception {
        send(request("/api/personal-config").DELETE());
        FileSystemUtils.deleteRecursively(CLAUDE_HOME);
        Files.createDirectories(CLAUDE_HOME);
    }

    @Test
    void readsSkillsAndOldCommands() throws Exception {
        var details = details("SKILL", "deploy");
        assertThat(details.get("files").toString()).contains("SKILL.md", "scripts/run.sh");
        assertThat(details.get("findings").toString()).contains("SCRIPTS", "Bash(git *)");
        assertThat(file("SKILL", "deploy", "scripts/run.sh")).contains("echo oi");
        assertThat(details("COMMAND", "front/tela.md").get("findings").toString())
                .contains("LOAD_COMMANDS");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "../../../segredo.txt",
                "..",
                "C:/Windows/win.ini",
                "NUL",
                "a/../../x",
                "",
                "x:y",
                ".git/config"
            })
    void neverLeavesTheResource(String path) throws Exception {
        assertThat(
                        send(request(
                                        "/api/resources/file"
                                                + query("SKILL", "deploy")
                                                + "&file="
                                                + encode(path)))
                                .body())
                .doesNotContain("segredo", "[fonts]");
        assertThat(send(request("/api/resources/details" + query("SKILL", path))).statusCode())
                .isGreaterThanOrEqualTo(400);
        var created =
                post(
                        "/api/resources/create",
                        Map.of("ref", ref("RULE", projectId, path + ".md"), "text", "x"));
        if (created.statusCode()
                == 200) { // ".md" torna alguns nomes válidos, sempre dentro da pasta
            assertThat(body(created).at("/files/0/path").asString()).startsWith(".claude/rules/");
        }
    }

    @Test
    void createsEditsAndRestoresAnAgent() throws Exception {
        var ref = ref("AGENT", projectId, "revisao/revisor.md");
        apply(post("/api/resources/create", Map.of("ref", ref, "text", AGENT)));
        var file = project.resolve(".claude/agents/revisao/revisor.md");
        assertThat(file).hasContent(AGENT);
        assertThat(code(post("/api/resources/create", Map.of("ref", ref, "text", AGENT))))
                .isEqualTo("RESOURCE_EXISTS");

        var hash =
                get("/api/resources/file"
                                + query("AGENT", "revisao/revisor.md")
                                + "&file=revisor.md")
                        .get("hash")
                        .asString();
        apply(save(ref, "revisor.md", AGENT + "mais\n", hash));
        assertThat(file).hasContent(AGENT + "mais\n");
        assertThat(code(save(ref, "revisor.md", "x", hash))).isEqualTo("CHANGED_OUTSIDE");

        var versions = get("/api/resources/versions" + query("AGENT", "revisao/revisor.md"));
        assertThat(versions).hasSize(2);
        apply(
                post(
                        "/api/resources/restore",
                        Map.of(
                                "ref",
                                ref,
                                "operationId",
                                versions.get(0).get("operationId").asString())));
        assertThat(file).hasContent(AGENT);
    }

    @Test
    void refusesHeadersClaudeCodeCannotRead() throws Exception {
        for (var text :
                List.of(
                        "---\na: [\n---\n",
                        "sem cabeçalho",
                        "---\nname: a:b\ndescription: x\n---\n")) {
            assertThat(
                            code(
                                    post(
                                            "/api/resources/create",
                                            Map.of(
                                                    "ref",
                                                    ref("AGENT", projectId, "a.md"),
                                                    "text",
                                                    text))))
                    .isEqualTo("INVALID_HEADER");
        }
    }

    @Test
    void copiesBetweenProjectsAndAsksBeforeReplacing() throws Exception {
        var copy =
                new HashMap<String, Object>(
                        Map.of(
                                "ref",
                                ref("SKILL", projectId, "deploy"),
                                "scope",
                                "PROJECT",
                                "projectId",
                                otherId));
        apply(post("/api/resources/copy", copy));
        assertThat(other.resolve(".claude/skills/deploy/scripts/run.sh")).hasContent("echo oi");

        write(other.resolve(".claude/skills/deploy/SKILL.md"), "minha versão");
        write(other.resolve(".claude/skills/deploy/extra.txt"), "extra");
        assertThat(code(post("/api/resources/copy", copy))).isEqualTo("RESOURCE_EXISTS");
        copy.put("replace", true);
        var plan = post("/api/resources/copy", copy);
        assertThat(body(plan).get("warnings").toString()).contains("será substituída");
        var operation = apply(plan);
        assertThat(other.resolve(".claude/skills/deploy/extra.txt")).doesNotExist();
        apply(post("/api/operations/" + operation + "/undo", Map.of()));
        assertThat(other.resolve(".claude/skills/deploy/SKILL.md")).hasContent("minha versão");
        assertThat(other.resolve(".claude/skills/deploy/extra.txt")).hasContent("extra");
    }

    @Test
    void copyRestoreAndUndoSayWhenTheyWiden() throws Exception {
        var copy =
                Map.of(
                        "ref",
                        ref("SKILL", projectId, "deploy"),
                        "scope",
                        "PROJECT",
                        "projectId",
                        otherId);
        var plan = body(post("/api/resources/copy", copy));
        assertThat(plan.get("widens").asBoolean()).isTrue();
        assertThat(plan.get("warnings").toString()).contains("Bash(git *)", "run.sh");

        var removed =
                apply(
                        post(
                                "/api/resources/remove",
                                Map.of("ref", ref("SKILL", projectId, "deploy"))));
        assertThat(
                        body(post("/api/operations/" + removed + "/undo", Map.of()))
                                .get("widens")
                                .asBoolean())
                .isTrue();
        var restore =
                body(
                        post(
                                "/api/resources/restore",
                                Map.of(
                                        "ref",
                                        ref("SKILL", projectId, "deploy"),
                                        "operationId",
                                        removed)));
        assertThat(restore.get("widens").asBoolean()).isTrue();
        assertThat(restore.get("warnings").toString()).contains("Bash(git *)");
    }

    @Test
    void personalScopeNeedsWritePermission() throws Exception {
        var toPersonal = Map.of("ref", ref("SKILL", projectId, "deploy"), "scope", "USER");
        post("/api/personal-config", Map.of());
        assertThat(code(post("/api/resources/copy", toPersonal))).isEqualTo("PERSONAL_READ_ONLY");
        assertThat(CLAUDE_HOME.resolve("skills")).doesNotExist();

        post("/api/personal-config/write", Map.of());
        var plan = post("/api/resources/copy", toPersonal);
        assertThat(body(plan).get("warnings").toString()).contains("prevalecer", "app");
        apply(plan);
        assertThat(CLAUDE_HOME.resolve("skills/deploy/SKILL.md")).exists();

        var items = get("/api/resources?kind=SKILL");
        var fingerprints =
                items.valueStream()
                        .filter(item -> item.get("name").asString().equals("deploy"))
                        .map(item -> item.get("fingerprint").asString())
                        .distinct();
        assertThat(fingerprints).hasSize(1);
    }

    @Test
    void editsHeaderFieldsWithoutTouchingTheDisk() throws Exception {
        var changes = new HashMap<String, Object>();
        changes.put("model", "opus");
        changes.put("description", null);
        var response = post("/api/resources/header", Map.of("text", AGENT, "changes", changes));
        assertThat(body(response).get("text").asString())
                .isEqualTo("---\nname: revisor\nmodel: opus\n---\nfaça\n");
        assertThat(body(response).at("/fields/model").asString()).isEqualTo("opus");
    }

    @Test
    void organizesByLabels() throws Exception {
        send(
                "PUT",
                "/api/resources/labels",
                Map.of(
                        "kind",
                        "SKILL",
                        "name",
                        "deploy",
                        "labels",
                        List.of("Entrega", "entrega", "Git")));
        assertThat(item("deploy").get("labels").toString()).isEqualTo("[\"Entrega\",\"Git\"]");
        send(
                "PUT",
                "/api/resources/labels",
                Map.of("kind", "SKILL", "name", "deploy", "labels", List.of()));
        assertThat(item("deploy").get("labels")).isEmpty();
    }

    @Test
    void exportsSkillAsZipWithItsFolder() throws Exception {
        var target = temp.toRealPath().resolve("deploy.zip");
        var response =
                post(
                        "/api/resources/export",
                        Map.of(
                                "ref",
                                ref("SKILL", projectId, "deploy"),
                                "destination",
                                target.toString()));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
        try (var zip = new ZipFile(target.toFile())) {
            assertThat(zip.stream().map(entry -> entry.getName()))
                    .containsExactlyInAnyOrder("deploy/SKILL.md", "deploy/scripts/run.sh");
        }
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void linksInsideASkillAreListedButNotReadCopiedOrRemoved() throws Exception {
        var outside = Files.createDirectory(temp.toRealPath().resolve("fora"));
        write(outside.resolve("x.txt"), "segredo");
        TestFiles.createJunction(project.resolve(".claude/skills/deploy/atalho"), outside);

        assertThat(details("SKILL", "deploy").get("files").toString())
                .contains("{\"path\":\"atalho\",\"size\":null,\"readable\":false}")
                .doesNotContain("x.txt");
        assertThat(file("SKILL", "deploy", "atalho/x.txt")).doesNotContain("segredo");
        var ref = ref("SKILL", projectId, "deploy");
        assertThat(code(post("/api/resources/remove", Map.of("ref", ref)))).isEqualTo("INCOMPLETE");
        assertThat(
                        code(
                                post(
                                        "/api/resources/copy",
                                        Map.of(
                                                "ref",
                                                ref,
                                                "scope",
                                                "PROJECT",
                                                "projectId",
                                                otherId))))
                .isEqualTo("INCOMPLETE");
        assertThat(outside.resolve("x.txt")).exists();
    }

    private JsonNode item(String name) throws Exception {
        return get("/api/resources?kind=SKILL")
                .valueStream()
                .filter(item ->
                        item.get("name").asString().equals(name)
                                && item.get("projectId").asString().equals(projectId))
                .findFirst()
                .orElseThrow();
    }

    private HttpResponse<String> save(
            Map<String, String> ref, String file, String text, String hash) throws Exception {
        return post(
                "/api/resources/save",
                Map.of("ref", ref, "file", file, "text", text, "baseHash", hash));
    }

    private static String code(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isGreaterThanOrEqualTo(400);
        return body(response).get("code").asString();
    }

    private static Map<String, String> ref(String kind, String projectId, String path) {
        return Map.of("kind", kind, "scope", "PROJECT", "projectId", projectId, "path", path);
    }

    private JsonNode details(String kind, String path) throws Exception {
        return get("/api/resources/details" + query(kind, path));
    }

    private String file(String kind, String path, String file) throws Exception {
        return get("/api/resources/file" + query(kind, path) + "&file=" + encode(file)).toString();
    }

    private String query(String kind, String path) {
        return "?kind=" + kind + "&scope=PROJECT&projectId=" + projectId + "&path=" + encode(path);
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
