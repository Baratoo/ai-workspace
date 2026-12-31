package dev.aiworkspace;

import dev.aiworkspace.shared.ApiToken;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Sobe o backend real (Tomcat, SQLite em arquivo, Flyway) e fala HTTP como o desktop faz. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "logging.file.name=target/test-backend.log")
@Import(BackendTest.TokenConfiguration.class)
public abstract class BackendTest {

    protected static final String TOKEN = "t".repeat(43);

    @LocalServerPort protected int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) throws IOException {
        var directory = Files.createTempDirectory("aiw-test");
        registry.add("app.data-dir", () -> directory.toString().replace('\\', '/'));
    }

    protected HttpRequest.Builder request(String pathAndQuery) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + pathAndQuery))
                .header("Authorization", "Bearer " + TOKEN);
    }

    protected HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    protected static String json(Path path) {
        return "{\"path\":\"" + path.toString().replace("\\", "\\\\") + "\"}";
    }

    @TestConfiguration
    static class TokenConfiguration {
        @Bean
        ApiToken apiToken() {
            return new ApiToken(TOKEN);
        }
    }
}
