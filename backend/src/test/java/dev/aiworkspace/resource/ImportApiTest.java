package dev.aiworkspace.resource;

import static dev.aiworkspace.TestFiles.write;
import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.BackendTest;
import dev.aiworkspace.TestFiles;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.JsonNode;

class ImportApiTest extends BackendTest {

    private static final FakeGitHub GITHUB = new FakeGitHub();
    private static final String REPOSITORY = "https://github.com/dona/repo";
    private static final String NEW_COMMIT = "f".repeat(40);
    private static final String SKILL = "---\ndescription: Publica\nlicense: MIT\n---\ntexto\n";

    @TempDir Path temp;
    private Path project;
    private String skills;
    private String imports;
    private String projectId;

    @DynamicPropertySource
    static void github(DynamicPropertyRegistry registry) {
        registry.add("app.github-api", GITHUB::url);
        registry.add("app.github-raw", GITHUB::url);
    }

    @BeforeEach
    void createProject() throws Exception {
        GITHUB.reset();
        project = Files.createDirectory(temp.toRealPath().resolve("app"));
        skills = "/api/projects/" + addProject(project) + "/skills";
        projectId = idOf(skills);
        imports = "/api/imports";
    }

    @Test
    void installsExactlyWhatWasInspectedAndRecordsTheOrigin() throws Exception {
        GITHUB.file("skills/deploy/SKILL.md", SKILL)
                .file("skills/deploy/scripts/run.sh", "echo oi\n")
                .file("skills/outra/SKILL.md", "outra")
                .file("README.md", "fora");

        var source = open(REPOSITORY + "/tree/main/skills");
        assertThat(source.get("commit").asString()).isEqualTo(FakeGitHub.COMMIT);
        assertThat(source.get("candidates")).hasSize(2);

        var preview = prepare(source, "skills/deploy");
        assertThat(preview.get("findings").toString()).contains("SCRIPTS");
        assertThat(project.resolve(".claude")).doesNotExist();
        assertThat(
                        get(imports + "/" + id(source) + "/file?path=scripts/run.sh")
                                .get("text")
                                .asString())
                .isEqualTo("echo oi\n");

        assertThat(install(source, preview).statusCode()).isEqualTo(200);

        assertThat(files(project))
                .containsExactlyInAnyOrder(
                        ".claude/skills/deploy/SKILL.md", ".claude/skills/deploy/scripts/run.sh");
        assertThat(project.resolve(".claude/skills/deploy/SKILL.md")).hasContent(SKILL);
        var origin = details("deploy").get("origin");
        assertThat(origin.get("commit").asString()).isEqualTo(FakeGitHub.COMMIT);
        assertThat(origin.get("url").asString())
                .isEqualTo(REPOSITORY + "/tree/" + FakeGitHub.COMMIT + "/skills/deploy");
        assertThat(origin.get("modified").asBoolean()).isFalse();

        write(project.resolve(".claude/skills/deploy/SKILL.md"), "mudou");
        assertThat(details("deploy").at("/origin/modified").asBoolean()).isTrue();
    }

    @Test
    void importAndUpdateSayWhenTheyWiden() throws Exception {
        GITHUB.file("deploy/SKILL.md", SKILL);
        var source = open(REPOSITORY);
        var preview = prepare(source, "deploy");
        assertThat(preview.get("widens").asBoolean()).isFalse();
        install(source, preview);

        GITHUB.publish(NEW_COMMIT);
        GITHUB.file("deploy/SKILL.md", SKILL.replace("license", "allowed-tools: Bash\nlicense"));
        write(project.resolve(".claude/skills/deploy/SKILL.md"), "minha");
        var update = body(post("/api/resources/update", Map.of("ref", ref("deploy"))));
        assertThat(update.get("widens").asBoolean()).isTrue();
        assertThat(update.get("warnings").toString()).contains("Você alterou", "(Bash)");

        FileSystemUtils.deleteRecursively(project.resolve(".claude"));
        var again = prepare(open(REPOSITORY), "deploy");
        assertThat(again.get("widens").asBoolean()).isTrue();
        assertThat(again.get("warnings")).isEmpty(); // já estão nos pontos de atenção
    }

    @Test
    void removesAndUndoesKeepingTheOriginAndLocalFiles() throws Exception {
        GITHUB.file("SKILL.md", "---\nname: raiz\n---\nx").file("a/b.txt", "b");
        var source = open(REPOSITORY);
        install(source, prepare(source, ""));
        var folder = project.resolve(".claude/skills/raiz");
        write(folder.resolve("anotacao.txt"), "minha");

        var operation = apply(post("/api/resources/remove", Map.of("ref", ref("raiz"))));
        assertThat(files(project)).isEmpty();

        apply(post("/api/operations/" + operation + "/undo", Map.of()));
        assertThat(folder.resolve("anotacao.txt")).hasContent("minha");
        assertThat(folder.resolve("a/b.txt")).hasContent("b");
        assertThat(details("raiz").at("/origin/modified").asBoolean()).isTrue();
        assertThat(details("raiz").at("/origin/commit").asString()).isEqualTo(FakeGitHub.COMMIT);
    }

    @Test
    void updatesShowsBothSidesKeepsLocalFilesAndCanBeUndone() throws Exception {
        GITHUB.file("deploy/SKILL.md", SKILL)
                .file("deploy/velho.txt", "v")
                .file("deploy/a.txt", "1");
        var source = open(REPOSITORY);
        install(source, prepare(source, "deploy"));
        var folder = project.resolve(".claude/skills/deploy");
        assertThat(check().get("state").asString()).isEqualTo("UP_TO_DATE");

        GITHUB.publish(NEW_COMMIT);
        GITHUB.file("README.md", "outra coisa");
        assertThat(check().get("state").asString()).isEqualTo("UP_TO_DATE");

        GITHUB.file("deploy/a.txt", "2").file("deploy/novo.txt", "n");
        GITHUB.delete("deploy/velho.txt");
        write(folder.resolve("a.txt"), "minha edição");
        write(folder.resolve("nota.txt"), "só minha");
        var update = check();
        assertThat(update.get("state").asString()).isEqualTo("AVAILABLE");
        assertThat(update.get("remoteChanges").toString())
                .isEqualTo("[\"a.txt\",\"novo.txt\",\"velho.txt\"]");
        assertThat(update.get("localChanges").toString()).isEqualTo("[\"a.txt\",\"nota.txt\"]");

        var plan = post("/api/resources/update", Map.of("ref", ref("deploy")));
        assertThat(body(plan).get("warnings").toString()).contains("a.txt").doesNotContain("nota");
        var operation = apply(plan);
        assertThat(files(folder))
                .containsExactlyInAnyOrder("SKILL.md", "a.txt", "novo.txt", "nota.txt");
        assertThat(folder.resolve("a.txt")).hasContent("2");
        assertThat(details("deploy").at("/origin/commit").asString()).isEqualTo(NEW_COMMIT);
        assertThat(check().get("state").asString()).isEqualTo("UP_TO_DATE");

        apply(post("/api/operations/" + operation + "/undo", Map.of()));
        assertThat(folder.resolve("a.txt")).hasContent("minha edição");
        assertThat(folder.resolve("velho.txt")).hasContent("v");
        assertThat(details("deploy").at("/origin/commit").asString()).isEqualTo(FakeGitHub.COMMIT);
    }

    @Test
    void noticesWhenTheSourceNoLongerHasTheSkill() throws Exception {
        GITHUB.file("deploy/SKILL.md", SKILL);
        var source = open(REPOSITORY);
        install(source, prepare(source, "deploy"));
        GITHUB.publish(NEW_COMMIT);
        GITHUB.delete("deploy/SKILL.md");
        assertThat(check().get("state").asString()).isEqualTo("REMOVED_UPSTREAM");
    }

    @Test
    void importsFromALocalFolderAndRefusesLinks() throws Exception {
        var folder = temp.toRealPath().resolve("minha-skill");
        write(folder.resolve("SKILL.md"), SKILL);
        write(folder.resolve("scripts/x.ps1"), "x");
        var source = body(post("/api/imports/local", local("SKILL", folder)));
        assertThat(source.get("repository").isNull()).isTrue();
        var preview = prepare(source, "");
        assertThat(preview.get("findings").toString()).contains("SCRIPTS");
        install(source, preview);
        assertThat(project.resolve(".claude/skills/minha-skill/scripts/x.ps1")).hasContent("x");
        assertThat(details("minha-skill").get("origin").isNull()).isTrue();

        assertThat(code(post("/api/imports/local", local("SKILL", temp))))
                .isIn("NO_SKILL", "HAS_LINK");
        var agent = write(temp.resolve("revisor.md"), "---\nname: r\ndescription: d\n---\n");
        var opened = body(post("/api/imports/local", local("AGENT", agent)));
        install(opened, prepare(opened, ""));
        assertThat(project.resolve(".claude/agents/revisor.md")).exists();
    }

    @Test
    void importsAgentsFromARepository() throws Exception {
        GITHUB.file("plugins/x/agents/revisor.md", "---\nname: revisor\ndescription: d\n---\nx")
                .file("docs/leia.md", "não é subagent");
        var source = body(post(imports, Map.of("kind", "AGENT", "url", REPOSITORY)));
        assertThat(source.get("candidates")).hasSize(1);
        install(source, prepare(source, "plugins/x/agents/revisor.md"));
        assertThat(files(project)).containsExactly(".claude/agents/revisor.md");
    }

    @Test
    void keepsSourcesAndSearches() throws Exception {
        assertThat(post("/api/skill-sources", Map.of("url", REPOSITORY)).statusCode())
                .isEqualTo(204);
        post("/api/skill-sources", Map.of("url", REPOSITORY + "/tree/main/x"));
        assertThat(get("/api/skill-sources").toString()).isEqualTo("[\"dona/repo\"]");
        assertThat(get("/api/skill-sources/search?query=deploy").toString())
                .contains("\"license\":\"MIT\"", "\"stars\":42");
        send(request("/api/skill-sources/dona/repo").DELETE());
        assertThat(get("/api/skill-sources")).isEmpty();
        assertThat(code(post("/api/skill-sources", Map.of("url", "https://evil.example/a/b"))))
                .isEqualTo("INVALID_URL");
    }

    @Test
    void neverOverwritesOrRemovesWhatItDidNotInstall() throws Exception {
        write(project.resolve(".claude/skills/deploy/SKILL.md"), "minha");
        GITHUB.file("deploy/SKILL.md", SKILL);
        var source = open(REPOSITORY);
        var preview = prepare(source, "deploy");
        assertThat(preview.get("exists").asBoolean()).isTrue();

        assertThat(preview.get("changeId").isNull()).isTrue();
        assertThat(files(project)).containsExactly(".claude/skills/deploy/SKILL.md");
        assertThat(project.resolve(".claude/skills/deploy/SKILL.md")).hasContent("minha");
    }

    @Test
    void warnsWhenPersonalSkillWins() throws Exception {
        write(CLAUDE_HOME.resolve("skills/deploy/SKILL.md"), "pessoal");
        post("/api/personal-config", Map.of());
        try {
            GITHUB.file("deploy/SKILL.md", SKILL);
            assertThat(prepare(open(REPOSITORY), "deploy").get("warnings").toString())
                    .contains("Skill pessoal com este nome");
        } finally {
            send(request("/api/personal-config").DELETE());
            FileSystemUtils.deleteRecursively(CLAUDE_HOME);
            Files.createDirectories(CLAUDE_HOME);
        }
    }

    @Test
    void refusesContentThatDoesNotMatchTheCommit() throws Exception {
        GITHUB.file("deploy/SKILL.md", SKILL).tamper("deploy/SKILL.md", "trocado");
        assertThat(prepareCode("deploy")).isEqualTo("INTEGRITY");
    }

    @Test
    void refusesInstallWithoutTheInspectedFingerprint() throws Exception {
        GITHUB.file("deploy/SKILL.md", SKILL);
        var source = open(REPOSITORY);
        var preview = prepare(source, "deploy");
        var response =
                post(
                        "/api/changes/" + preview.get("changeId").asString() + "/apply",
                        Map.of("fingerprint", "outra"));
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(files(project)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "../fora.txt",
                "a/../../fora.txt",
                "/raiz.txt",
                "C:/x.txt",
                "a\\..\\..\\fora.txt",
                "NUL",
                "sub/com1.txt",
                "nota.txt:fluxo",
                "ponto./x",
                "espaco /x",
                ".git/config",
                "a//b",
                "tab\tx"
            })
    void refusesDangerousPaths(String path) throws Exception {
        GITHUB.file("deploy/SKILL.md", SKILL).file("deploy/" + path, "x");
        assertThat(prepareCode("deploy")).isEqualTo("UNSAFE_PATH");
        assertThat(files(temp)).isEmpty();
    }

    @Test
    void refusesLinksSubmodulesAndNameClashes() throws Exception {
        GITHUB.file("deploy/SKILL.md", SKILL).entry("deploy/link", "120000", "blob");
        assertThat(prepareCode("deploy")).isEqualTo("HAS_LINK");

        GITHUB.reset();
        GITHUB.file("deploy/SKILL.md", SKILL).entry("deploy/sub", "160000", "commit");
        assertThat(prepareCode("deploy")).isEqualTo("HAS_LINK");

        GITHUB.reset();
        GITHUB.file("deploy/SKILL.md", SKILL).file("deploy/a.txt", "1").file("deploy/A.txt", "2");
        assertThat(prepareCode("deploy")).isEqualTo("UNSAFE_PATH");
    }

    @Test
    void enforcesLimitsBeforeDownloading() throws Exception {
        GITHUB.file("deploy/SKILL.md", SKILL).file("deploy/grande.txt", new byte[1024 * 1024 + 1]);
        assertThat(prepareCode("deploy")).isEqualTo("TOO_LARGE");

        GITHUB.reset();
        GITHUB.file("deploy/SKILL.md", SKILL);
        for (var i = 0; i < 200; i++) {
            GITHUB.file("deploy/f" + i, "x");
        }
        assertThat(prepareCode("deploy")).isEqualTo("TOO_LARGE");
        assertThat(GITHUB.requests).noneMatch(path -> path.startsWith("/dona/"));
    }

    @Test
    void pluginCannotBeInstalled() throws Exception {
        GITHUB.file("deploy/SKILL.md", SKILL).file("deploy/.claude-plugin/plugin.json", "{}");
        var source = open(REPOSITORY);
        var preview = prepare(source, "deploy");
        assertThat(preview.get("blocked").asBoolean()).isTrue();
        assertThat(preview.get("changeId").isNull()).isTrue();
        assertThat(files(project)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"synced", "Anthropic-Skills", "con", "tem espaço"})
    void refusesReservedNames(String name) throws Exception {
        GITHUB.file(name + "/SKILL.md", SKILL);
        assertThat(prepareCode(name)).isEqualTo("INVALID_NAME");
    }

    @Test
    void resolvesBranchWithSlashAndExplainsFailures() throws Exception {
        GITHUB.branch = "feat/nova";
        GITHUB.file("s/x/SKILL.md", SKILL);
        assertThat(open(REPOSITORY + "/blob/feat/nova/s/x/SKILL.md").get("candidates")).hasSize(1);

        assertThat(code(tryOpen("https://github.com/dona/privado"))).isEqualTo("NOT_FOUND");
        assertThat(code(tryOpen(REPOSITORY + "/tree/feat/nova/vazio"))).isEqualTo("NO_SKILL");
        GITHUB.truncated = true;
        assertThat(code(tryOpen(REPOSITORY))).isEqualTo("TOO_LARGE");
        GITHUB.rateLimited = true;
        assertThat(code(tryOpen(REPOSITORY))).isEqualTo("RATE_LIMITED");
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void refusesToInstallOrRemoveThroughAJunction() throws Exception {
        var outside = Files.createDirectory(temp.toRealPath().resolve("fora"));
        TestFiles.createJunction(project.resolve(".claude"), outside);
        GITHUB.file("deploy/SKILL.md", SKILL);
        var source = open(REPOSITORY);
        assertThat(install(source, prepare(source, "deploy")).statusCode()).isEqualTo(403);
        assertThat(files(outside)).isEmpty();
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void removalNeverDeletesThroughALinkInsideTheSkill() throws Exception {
        GITHUB.file("deploy/SKILL.md", SKILL);
        var source = open(REPOSITORY);
        install(source, prepare(source, "deploy"));
        var outside = Files.createDirectory(temp.toRealPath().resolve("fora"));
        write(outside.resolve("importante.txt"), "x");
        TestFiles.createJunction(project.resolve(".claude/skills/deploy/atalho"), outside);

        assertThat(code(post("/api/resources/remove", Map.of("ref", ref("deploy")))))
                .isEqualTo("INCOMPLETE");
        assertThat(outside.resolve("importante.txt")).exists();
        assertThat(project.resolve(".claude/skills/deploy/SKILL.md")).exists();
    }

    private Map<String, String> ref(String name) {
        return Map.of("kind", "SKILL", "scope", "PROJECT", "projectId", projectId, "path", name);
    }

    private static Map<String, String> local(String kind, Path path) {
        return Map.of("kind", kind, "path", path.toString());
    }

    private JsonNode check() throws Exception {
        var response = post("/api/resources/update-check", Map.of("ref", ref("deploy")));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return body(response);
    }

    private HttpResponse<String> tryOpen(String url) throws Exception {
        return post(imports, Map.of("kind", "SKILL", "url", url));
    }

    private JsonNode open(String url) throws Exception {
        var response = tryOpen(url);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return body(response);
    }

    private HttpResponse<String> tryPrepare(JsonNode source, String path) throws Exception {
        return post(
                imports + "/" + id(source) + "/prepare",
                Map.of("path", path, "scope", "PROJECT", "projectId", projectId));
    }

    private JsonNode prepare(JsonNode source, String path) throws Exception {
        var response = tryPrepare(source, path);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return body(response);
    }

    private String prepareCode(String path) throws Exception {
        return code(tryPrepare(open(REPOSITORY), path));
    }

    private HttpResponse<String> install(JsonNode source, JsonNode preview) throws Exception {
        return post(
                "/api/changes/" + preview.get("changeId").asString() + "/apply",
                Map.of("fingerprint", preview.get("fingerprint").asString()));
    }

    private JsonNode details(String name) throws Exception {
        return get(
                "/api/resources/details?kind=SKILL&scope=PROJECT&projectId="
                        + projectId
                        + "&path="
                        + name);
    }

    private static String code(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isGreaterThanOrEqualTo(400);
        return body(response).get("code").asString();
    }

    private static String id(JsonNode source) {
        return source.get("id").asString();
    }

    private static String idOf(String path) {
        return path.split("/")[3];
    }

    private static List<String> files(Path folder) throws Exception {
        try (Stream<Path> walk = Files.walk(folder)) {
            return walk.filter(Files::isRegularFile)
                    .map(path -> folder.relativize(path).toString().replace('\\', '/'))
                    .toList();
        }
    }
}
