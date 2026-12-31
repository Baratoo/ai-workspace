package dev.aiworkspace.workspace;

import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.BackendTest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class AuthorizedDirectoryApiTest extends BackendTest {

    private static final String BASE = "/api/authorized-directories";

    @TempDir Path temp;

    @Test
    void authorizesListsAndRevokesWithoutTouchingFiles() throws Exception {
        Files.createDirectory(temp.resolve("src"));
        Files.writeString(temp.resolve("a.txt"), "12345");

        var created = authorize(temp);
        assertThat(created.statusCode()).isEqualTo(201);
        var id = idOf(created);

        assertThat(send(request(BASE + "/" + id + "/entries")).body())
                .isEqualTo(
                        "{\"entries\":[{\"name\":\"src\",\"type\":\"DIRECTORY\",\"size\":null},"
                                + "{\"name\":\"a.txt\",\"type\":\"FILE\",\"size\":5}],"
                                + "\"truncated\":false}");

        assertThat(send(request(BASE + "/" + id).DELETE()).statusCode()).isEqualTo(204);
        assertThat(send(request(BASE + "/" + id + "/entries")).statusCode()).isEqualTo(404);
        assertThat(temp.resolve("a.txt")).exists();
    }

    @Test
    void authorizingTheSameFolderTwiceKeepsOneRecord() throws Exception {
        assertThat(idOf(authorize(temp))).isEqualTo(idOf(authorize(temp)));
    }

    @Test
    void reportsTraversalAsProblemDetail() throws Exception {
        var id = idOf(authorize(temp));

        var response = send(request(BASE + "/" + id + "/entries?path=..%2F.."));

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValue("application/problem+json");
        assertThat(response.body()).contains("\"code\":\"ACCESS_DENIED\"");
    }

    @Test
    void rejectsBlankPath() throws Exception {
        var response =
                send(
                        request(BASE)
                                .header("Content-Type", "application/json")
                                .POST(BodyPublishers.ofString("{\"path\":\" \"}")));
        assertThat(response.statusCode()).isEqualTo(400);
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void showsJunctionAsLinkWithoutFollowingIt() throws Exception {
        var root = Files.createDirectory(temp.resolve("raiz"));
        AuthorizedPathResolverTest.createJunction(
                root.resolve("atalho"), Files.createDirectory(temp.resolve("fora")));

        var id = idOf(authorize(root));

        assertThat(send(request(BASE + "/" + id + "/entries")).body())
                .contains("{\"name\":\"atalho\",\"type\":\"LINK\",\"size\":null}");
    }

    private HttpResponse<String> authorize(Path path) throws Exception {
        return send(
                request(BASE)
                        .header("Content-Type", "application/json")
                        .POST(BodyPublishers.ofString(json(path))));
    }

    private static String idOf(HttpResponse<String> response) {
        return response.body().replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
    }
}
