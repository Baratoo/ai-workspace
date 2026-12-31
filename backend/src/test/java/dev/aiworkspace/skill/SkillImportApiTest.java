package dev.aiworkspace.skill;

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

class SkillImportApiTest extends BackendTest {

    private static final FakeGitHub GITHUB = new FakeGitHub();
    private static final String REPOSITORY = "https://github.com/dona/repo";
    private static final String SKILL = "---\ndescription: Publica\nlicense: MIT\n---\ntexto\n";

    @TempDir Path temp;
    private Path project;
    private String skills;
    private String imports;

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
        imports = "/api/projects/" + idOf(skills) + "/skill-imports";
    }

    @Test
    void installsExactlyWhatWasInspectedAndRecordsTheOrigin() throws Exception {
        GITHUB.file("skills/deploy/SKILL.md", SKILL)
                .file("skills/deploy/scripts/run.sh", "echo oi\n")
                .file("skills/outra/SKILL.md", "outra")
                .file("README.md", "fora");

        var source = open(REPOSITORY + "/tree/main/skills");
        assertThat(source.get("commit").asString()).isEqualTo(FakeGitHub.COMMIT);
        assertThat(source.get("skills")).hasSize(2);

        var preview = prepare(source, "skills/deploy");
        assertThat(preview.get("findings").toString()).contains("SCRIPTS");
        assertThat(project.resolve(".claude")).doesNotExist();
        assertThat(
                        get(imports + "/" + id(source) + "/file?path=scripts/run.sh")
                                .get("text")
                                .asString())
                .isEqualTo("echo oi\n");

        assertThat(install(source, preview).statusCode()).isEqualTo(201);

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
    void removesToBackupAndRestores() throws Exception {
        GITHUB.file("SKILL.md", "---\nname: raiz\n---\nx").file("a/b.txt", "b");
        var source = open(REPOSITORY);
        install(source, prepare(source, ""));
        var folder = project.resolve(".claude/skills/raiz");
        write(folder.resolve("anotacao.txt"), "minha");

        assertThat(send(request(skills + "/imported/raiz").DELETE()).statusCode()).isEqualTo(204);
        assertThat(files(project)).isEmpty();

        var removed = get(skills + "/removed").get(0);
        var restored = post(skills + "/removed/" + removed.get("id").asString(), Map.of());
        assertThat(restored.statusCode()).as(restored.body()).isEqualTo(204);
        assertThat(folder.resolve("anotacao.txt")).hasContent("minha");
        assertThat(folder.resolve("a/b.txt")).hasContent("b");
        assertThat(get(skills + "/removed")).isEmpty();
        assertThat(details("raiz").at("/origin/modified").asBoolean()).isTrue();
    }

    @Test
    void neverOverwritesOrRemovesWhatItDidNotInstall() throws Exception {
        write(project.resolve(".claude/skills/deploy/SKILL.md"), "minha");
        GITHUB.file("deploy/SKILL.md", SKILL);
        var source = open(REPOSITORY);
        var preview = prepare(source, "deploy");
        assertThat(preview.get("alreadyExists").asBoolean()).isTrue();

        var response = install(source, preview);

        assertThat(code(response)).isEqualTo("SKILL_EXISTS");
        assertThat(send(request(skills + "/imported/deploy").DELETE()).statusCode()).isEqualTo(404);
        assertThat(files(project)).containsExactly(".claude/skills/deploy/SKILL.md");
        assertThat(project.resolve(".claude/skills/deploy/SKILL.md")).hasContent("minha");
    }

    @Test
    void warnsWhenPersonalSkillWins() throws Exception {
        write(CLAUDE_HOME.resolve("skills/deploy/SKILL.md"), "pessoal");
        post("/api/personal-config", Map.of());
        try {
            GITHUB.file("deploy/SKILL.md", SKILL);
            assertThat(prepare(open(REPOSITORY), "deploy").get("personalWins").asBoolean())
                    .isTrue();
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
        prepare(source, "deploy");
        var response =
                post(imports + "/" + id(source) + "/install", Map.of("fingerprint", "outra"));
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
        assertThat(code(install(source, prepare(source, "deploy")))).isEqualTo("BLOCKED");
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
        assertThat(open(REPOSITORY + "/blob/feat/nova/s/x/SKILL.md").get("skills")).hasSize(1);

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

        assertThat(code(send(request(skills + "/imported/deploy").DELETE()))).isEqualTo("HAS_LINK");
        assertThat(outside.resolve("importante.txt")).exists();
        assertThat(project.resolve(".claude/skills/deploy/SKILL.md")).exists();
    }

    private HttpResponse<String> tryOpen(String url) throws Exception {
        return post(imports, Map.of("url", url));
    }

    private JsonNode open(String url) throws Exception {
        var response = tryOpen(url);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return body(response);
    }

    private HttpResponse<String> tryPrepare(JsonNode source, String path) throws Exception {
        return post(imports + "/" + id(source) + "/prepare", Map.of("path", path));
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
                imports + "/" + id(source) + "/install",
                Map.of("fingerprint", preview.get("fingerprint").asString()));
    }

    private JsonNode details(String name) throws Exception {
        return get(skills + "/details?kind=SKILL&scope=PROJECT&name=" + name);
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
