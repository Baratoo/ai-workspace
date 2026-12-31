package dev.aiworkspace.github;

import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Hashes;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Fala com o GitHub, só para ler. Não segue redirecionamentos: o token nunca vai a outro endereço.
 *
 * <p>Guarda na memória as respostas recentes e pergunta se mudaram. Com conta, a resposta "não
 * mudou" não gasta o limite de consultas.
 */
@Component
public class GitHubApi {

    public static final String JSON = "application/vnd.github+json";

    private static final String VERSION = "2026-03-10";
    private static final int MAX_CACHED = 100;
    private static final int MAX_CACHED_BYTES = 512 * 1024;

    /**
     * @param resetAt quando o limite volta ao total
     */
    public record Limit(int total, int remaining, Instant resetAt) {}

    /**
     * @param more há outra página
     * @param limit nulo se o GitHub não informou
     */
    public record Answer(int status, byte[] body, boolean more, Limit limit) {}

    private record Cached(String etag, byte[] body, boolean more) {}

    private final Map<String, Cached> cache =
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Cached> eldest) {
                    return size() > MAX_CACHED;
                }
            };

    private final HttpClient http =
            HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();
    private final String api;
    private final String raw;

    GitHubApi(
            @Value("${app.github-api:https://api.github.com}") String api,
            @Value("${app.github-raw:https://raw.githubusercontent.com}") String raw) {
        this.api = api;
        this.raw = raw;
    }

    /**
     * @param path começa com barra e já está codificado
     */
    public Answer get(String path, String accept, int maxBytes) {
        return send(api + path, accept, maxBytes, GitHubToken.current());
    }

    /** Para threads que não são a da requisição. */
    public Answer get(String path, String accept, int maxBytes, String token) {
        return send(api + path, accept, maxBytes, token);
    }

    /** Arquivo de repositório público, fora do limite de consultas. Vai sem token. */
    public Answer raw(String path, int maxBytes) {
        return send(raw + path, "*/*", maxBytes, null);
    }

    private Answer send(String url, String accept, int maxBytes, String token) {
        // A chave inclui a conta: uma nunca recebe o que foi lido por outra.
        var key =
                Hashes.sha256(
                        (token + "\n" + accept + "\n" + url).getBytes(StandardCharsets.UTF_8));
        Cached known;
        synchronized (cache) {
            known = cache.get(key);
        }
        var request =
                HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(30))
                        .header("Accept", accept)
                        .header("X-GitHub-Api-Version", VERSION)
                        .header("User-Agent", "ai-workspace");
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (known != null) {
            request.header("If-None-Match", known.etag());
        }
        try {
            var response = http.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            var limit = limit(response);
            try (var body = response.body()) {
                var status = response.statusCode();
                requireAllowed(status, response, limit, token);
                if (status == 304 && known != null) {
                    return new Answer(200, known.body(), known.more(), limit);
                }
                var bytes = body.readNBytes(maxBytes + 1);
                if (bytes.length > maxBytes && status == 200) {
                    throw ApiException.rejected(
                            "TOO_LARGE", "A resposta do GitHub é grande demais.");
                }
                var more =
                        response.headers().firstValue("Link").orElse("").contains("rel=\"next\"");
                var etag = response.headers().firstValue("ETag").orElse(null);
                if (status == 200 && etag != null && bytes.length <= MAX_CACHED_BYTES) {
                    synchronized (cache) {
                        cache.put(key, new Cached(etag, bytes, more));
                    }
                }
                return new Answer(status, bytes, more, limit);
            }
        } catch (IOException e) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "OFFLINE",
                    "Não foi possível falar com o GitHub. Verifique a conexão e tente de novo.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unexpected();
        }
    }

    private static void requireAllowed(
            int status, HttpResponse<?> response, Limit limit, String token) {
        var exhausted = limit != null && limit.remaining() == 0;
        var asked = response.headers().firstValue("Retry-After").isPresent();
        if (status == 429 || (status == 403 && (exhausted || asked))) {
            var when =
                    exhausted
                            ? " O limite volta às "
                                    + DateTimeFormatter.ofPattern("HH:mm")
                                            .withZone(ZoneId.systemDefault())
                                            .format(limit.resetAt())
                                    + "."
                            : " Espere um minuto e tente de novo.";
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "RATE_LIMITED",
                    (token == null
                                    ? "O GitHub limita consultas sem conta: 60 por hora, e 10"
                                            + " pesquisas por minuto."
                                    : "O GitHub pediu uma pausa nas consultas.")
                            + when);
        }
        if (status == 401) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "GITHUB_LOGIN",
                    "O GitHub não aceita mais esta conexão. Conecte a conta de novo.");
        }
        if (status == 403) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "GITHUB_FORBIDDEN",
                    "O GitHub negou esta consulta. Confira as permissões do GitHub App e se a"
                            + " organização o autorizou.");
        }
    }

    private static Limit limit(HttpResponse<?> response) {
        var headers = response.headers();
        try {
            return new Limit(
                    (int) headers.firstValueAsLong("X-RateLimit-Limit").orElse(0),
                    (int) headers.firstValueAsLong("X-RateLimit-Remaining").orElseThrow(),
                    Instant.ofEpochSecond(headers.firstValueAsLong("X-RateLimit-Reset").orElse(0)));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Codifica cada parte, mantendo as barras. */
    public static String encodePath(String path) {
        return Stream.of(path.split("/")).map(GitHubApi::encode).collect(Collectors.joining("/"));
    }

    public static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }

    public static ApiException unexpected() {
        return new ApiException(
                HttpStatus.BAD_GATEWAY,
                "GITHUB_FAILED",
                "O GitHub não respondeu como esperado. Tente de novo.");
    }
}
