package dev.aiworkspace;

import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.shared.ApiToken;
import dev.aiworkspace.shared.DataCipher;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Sobe o backend real (Tomcat, SQLite em arquivo, Flyway) e fala HTTP como o desktop faz. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "logging.file.name=target/test-backend.log")
@Import(BackendTest.TokenConfiguration.class)
public abstract class BackendTest {

    protected static final JsonMapper JSON = JsonMapper.builder().build();
    protected static final String TOKEN = "t".repeat(43);

    /** Configuração pessoal e da organização falsas: nenhum teste toca as reais. */
    protected static final Path CLAUDE_HOME = temporaryDirectory("aiw-claude");

    protected static final Path MANAGED = temporaryDirectory("aiw-managed");

    @LocalServerPort protected int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        var directory = temporaryDirectory("aiw-test");
        registry.add("app.data-dir", () -> slashes(directory));
        registry.add("app.claude-home", () -> slashes(CLAUDE_HOME));
        registry.add("app.claude-json", () -> slashes(CLAUDE_HOME.resolve(".claude.json")));
        registry.add("app.git-path", () -> slashes(TestFiles.gitExecutable()));
        registry.add("app.managed-dir", () -> slashes(MANAGED));
    }

    private static Path temporaryDirectory(String prefix) {
        try {
            // Em target, e não na pasta temporária do usuário: o SQLite segura o arquivo até o fim.
            var parent = Files.createDirectories(Path.of("target/test-data"));
            return Files.createTempDirectory(parent, prefix).toRealPath();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static String slashes(Path path) {
        return path.toString().replace('\\', '/');
    }

    protected HttpRequest.Builder request(String pathAndQuery) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + pathAndQuery))
                .header("Authorization", "Bearer " + TOKEN);
    }

    protected HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    protected HttpResponse<String> post(String path, Object body) throws Exception {
        return send("POST", path, body);
    }

    protected HttpResponse<String> send(String method, String path, Object body) throws Exception {
        return send(
                request(path)
                        .header("Content-Type", "application/json")
                        .method(
                                method,
                                HttpRequest.BodyPublishers.ofString(
                                        JSON.writeValueAsString(body))));
    }

    protected JsonNode get(String path) throws Exception {
        var response = send(request(path));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return JSON.readTree(response.body());
    }

    protected static JsonNode body(HttpResponse<String> response) {
        return JSON.readTree(response.body());
    }

    /** Confirma uma prévia e devolve o ID da operação. */
    protected String apply(HttpResponse<String> plan) throws Exception {
        assertThat(plan.statusCode()).as(plan.body()).isEqualTo(200);
        var preview = body(plan);
        var response =
                post(
                        "/api/changes/" + preview.get("id").asString() + "/apply",
                        Map.of("fingerprint", preview.get("fingerprint").asString()));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return body(response).get("operationId").asString();
    }

    /** Cadastra a pasta como projeto individual e devolve o ID. */
    protected String addProject(Path path) throws Exception {
        var response = post("/api/projects/individual", Map.of("path", path.toString()));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return body(response).get("id").asString();
    }

    @TestConfiguration
    static class TokenConfiguration {
        @Bean
        DataCipher dataCipher() {
            return new DataCipher("A".repeat(43) + "=");
        }

        @Bean
        ApiToken apiToken() {
            return new ApiToken(TOKEN);
        }
    }
}
