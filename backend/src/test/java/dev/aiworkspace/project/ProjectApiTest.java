package dev.aiworkspace.project;

import static org.assertj.core.api.Assertions.assertThat;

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
import tools.jackson.databind.JsonNode;

class ProjectApiTest extends BackendTest {

    private static final String DIRECTORIES = "/api/authorized-directories";

    @TempDir Path temp;
    private Path base;

    @BeforeEach
    void realPath() throws Exception {
        base = temp.toRealPath();
    }

    @Test
    void addsDiscoveredProjectsAfterConfirmation() throws Exception {
        TestFiles.write(base.resolve("api/pom.xml"), "");
        TestFiles.write(base.resolve("erp/ERP.dproj"), "");
        var directory = authorize(base);

        var before = get(DIRECTORIES + "/" + directory + "/candidates");
        assertThat(before.get("candidates")).hasSize(2);
        assertThat(projectAt(base.resolve("api"))).isNull();

        var added = addFrom(directory, "api");
        assertThat(added.statusCode()).isEqualTo(201);

        var after = get(DIRECTORIES + "/" + directory + "/candidates").get("candidates");
        assertThat(after.get(0).get("added").asBoolean()).isTrue();
        assertThat(after.get(1).get("added").asBoolean()).isFalse();
        var project = projectAt(base.resolve("api"));
        assertThat(project.at("/markers/technologies/0").asString()).isEqualTo("Java (Maven)");
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void personalConfigurationIsNeverAProject() throws Exception {
        TestFiles.write(base.resolve("usuario/pom.xml"), "");
        TestFiles.createJunction(base.resolve("usuario/.claude"), CLAUDE_HOME);
        Files.createDirectories(CLAUDE_HOME.resolve("skills"));
        for (var path :
                List.of(base.resolve("usuario"), CLAUDE_HOME, CLAUDE_HOME.resolve("skills"))) {
            var response = post("/api/projects/individual", Map.of("path", path.toString()));
            assertThat(body(response).path("code").asString(""))
                    .as(path + response.body())
                    .isEqualTo("PERSONAL_CONFIG");
        }
        var directory = authorize(base);
        assertThat(get(DIRECTORIES + "/" + directory + "/candidates").get("candidates")).isEmpty();
        assertThat(addFrom(directory, "usuario").statusCode()).isEqualTo(422);

        // Cadastrado antes de virar a pasta pessoal: deixa de ser lido e gravado.
        var later = Files.createDirectory(base.resolve("depois"));
        var id = addProject(later);
        TestFiles.createJunction(later.resolve(".claude"), CLAUDE_HOME);
        assertThat(projectAt(later).get("available").asBoolean()).isFalse();
        assertThat(send(request("/api/resources?kind=SKILL&projectId=" + id)).body())
                .doesNotContain(CLAUDE_HOME.toString());
    }

    @Test
    void sameFolderAddedBothWaysIsOneProject() throws Exception {
        TestFiles.write(base.resolve("api/pom.xml"), "");
        var individual = addProject(base.resolve("api"));
        var directory = authorize(base);

        var again = body(addFrom(directory, "api")).get(0).get("id").asString();
        assertThat(again).isEqualTo(individual);

        // A autorização individual continua valendo mesmo sem o diretório.
        send(request(DIRECTORIES + "/" + directory).DELETE());
        assertThat(projectAt(base.resolve("api")).get("available").asBoolean()).isTrue();
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void pathDifferingOnlyInCaseIsTheSameProject() throws Exception {
        Files.createDirectory(base.resolve("App"));
        assertThat(addProject(base.resolve("app"))).isEqualTo(addProject(base.resolve("APP")));
    }

    @Test
    void removingIndividualProjectRemovesItsAuthorizationButNoFile() throws Exception {
        var file = TestFiles.write(base.resolve("solo/CLAUDE.md"), "x");
        var id = addProject(base.resolve("solo"));
        assertThat(get(DIRECTORIES).toString()).contains("solo");

        assertThat(send(request("/api/projects/" + id).DELETE()).statusCode()).isEqualTo(204);

        assertThat(get(DIRECTORIES).toString()).doesNotContain("solo");
        assertThat(file).exists();
    }

    @Test
    void revokingDirectoryRemovesItsProjects() throws Exception {
        Files.createDirectory(base.resolve("api"));
        var directory = authorize(base);
        addFrom(directory, "api");

        send(request(DIRECTORIES + "/" + directory).DELETE());

        assertThat(projectAt(base.resolve("api"))).isNull();
    }

    @Test
    void missingFolderStaysRegisteredAsUnavailable() throws Exception {
        var folder = Files.createDirectory(base.resolve("sumiu"));
        var id = addProject(folder);
        Files.delete(folder);

        assertThat(projectAt(folder).get("available").asBoolean()).isFalse();
        assertThat(send(request("/api/projects/" + id + "/entries")).statusCode()).isEqualTo(404);

        Files.createDirectory(folder);
        assertThat(projectAt(folder).get("available").asBoolean()).isTrue();
    }

    @Test
    void refusesPathsOutsideTheDirectory() throws Exception {
        var directory = authorize(Files.createDirectory(base.resolve("dentro")));
        Files.createDirectory(base.resolve("fora"));

        for (var path : List.of("../fora", "C:/Windows", "//servidor/x")) {
            assertThat(addFrom(directory, path).statusCode()).as(path).isEqualTo(403);
        }
    }

    @Test
    void listsEntriesOnlyInsideTheProject() throws Exception {
        TestFiles.write(base.resolve("api/src/a.txt"), "12345");
        TestFiles.write(base.resolve("vizinho/segredo.txt"), "segredo");
        var id = addProject(base.resolve("api"));

        assertThat(get("/api/projects/" + id + "/entries?path=src").toString())
                .isEqualTo(
                        "{\"entries\":[{\"name\":\"a.txt\",\"type\":\"FILE\",\"size\":5}],"
                                + "\"truncated\":false}");
        var escape = send(request("/api/projects/" + id + "/entries?path=..%2Fvizinho"));
        assertThat(escape.statusCode()).isEqualTo(403);
        assertThat(escape.headers().firstValue("Content-Type"))
                .hasValue("application/problem+json");
        assertThat(escape.body()).contains("\"code\":\"ACCESS_DENIED\"");
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void projectReplacedByJunctionLosesAccess() throws Exception {
        TestFiles.write(base.resolve("fora/segredo.txt"), "segredo");
        var root = Files.createDirectory(base.resolve("raiz"));
        var folder = Files.createDirectory(root.resolve("app"));
        var directory = authorize(root);
        var id = body(addFrom(directory, "app")).get(0).get("id").asString();
        Files.delete(folder);
        TestFiles.createJunction(folder, base.resolve("fora"));

        assertThat(send(request("/api/projects/" + id + "/entries")).statusCode()).isEqualTo(403);
        assertThat(projectAt(folder).get("available").asBoolean()).isFalse();
    }

    private String authorize(Path path) throws Exception {
        return body(post(DIRECTORIES, Map.of("path", path.toString()))).get("id").asString();
    }

    private java.net.http.HttpResponse<String> addFrom(String directory, String path)
            throws Exception {
        return post(DIRECTORIES + "/" + directory + "/projects", Map.of("paths", List.of(path)));
    }

    private JsonNode projectAt(Path path) throws Exception {
        for (var project : get("/api/projects")) {
            if (project.get("path").asString().equalsIgnoreCase(path.toString())) {
                return project;
            }
        }
        return null;
    }
}
