package dev.aiworkspace.workspace;

import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.BackendTest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AuthorizedDirectoryApiTest extends BackendTest {

    private static final String BASE = "/api/authorized-directories";

    @TempDir Path temp;

    @Test
    void authorizesAndRevokesWithoutTouchingFiles() throws Exception {
        Files.writeString(temp.resolve("a.txt"), "12345");

        var created = authorize(temp);
        assertThat(created.statusCode()).isEqualTo(201);
        var id = idOf(created);
        assertThat(get(BASE).toString()).contains(id);

        assertThat(send(request(BASE + "/" + id).DELETE()).statusCode()).isEqualTo(204);
        assertThat(get(BASE).toString()).doesNotContain(id);
        assertThat(temp.resolve("a.txt")).exists();
    }

    @Test
    void authorizingTheSameFolderTwiceKeepsOneRecord() throws Exception {
        assertThat(idOf(authorize(temp))).isEqualTo(idOf(authorize(temp)));
    }

    @Test
    void rejectsBlankPath() throws Exception {
        assertThat(post(BASE, Map.of("path", " ")).statusCode()).isEqualTo(400);
    }

    private HttpResponse<String> authorize(Path path) throws Exception {
        return post(BASE, Map.of("path", path.toString()));
    }

    private static String idOf(HttpResponse<String> response) {
        return body(response).get("id").asString();
    }
}
