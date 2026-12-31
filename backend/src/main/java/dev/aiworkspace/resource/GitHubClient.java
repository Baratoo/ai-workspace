package dev.aiworkspace.resource;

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
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lê repositórios públicos em um commit fixo. Sem conta, sem redirecionamento e sem ZIP: cada
 * arquivo é pedido pelo commit e conferido com o hash que o Git registrou.
 */
@Component
class GitHubClient {

    private static final int MAX_TREE_BYTES = 20 * 1024 * 1024;
    private static final int PARALLEL_DOWNLOADS = 8;

    /**
     * @param type {@code blob}, {@code tree} ou {@code commit} (submódulo)
     */
    record TreeEntry(String path, String mode, String type, String sha, Long size) {}

    private record Tree(List<TreeEntry> tree, boolean truncated) {}

    private record Answer(int status, byte[] body, String remaining) {}

    private final HttpClient http =
            HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();
    private final JsonMapper json;
    private final String api;
    private final String raw;

    GitHubClient(
            JsonMapper json,
            @Value("${app.github-api:https://api.github.com}") String api,
            @Value("${app.github-raw:https://raw.githubusercontent.com}") String raw) {
        this.json = json;
        this.api = api;
        this.raw = raw;
    }

    /**
     * @param license identificador SPDX, ou nulo se o GitHub não reconheceu nenhuma
     */
    record Repository(
            String fullName,
            String description,
            String license,
            int stars,
            String pushedAt,
            boolean archived,
            String url) {}

    private record RawLicense(String spdx_id) {}

    private record RawRepository(
            String full_name,
            String description,
            RawLicense license,
            Integer stargazers_count,
            String pushed_at,
            Boolean archived,
            String html_url) {

        Repository toRepository() {
            var spdx = license == null ? null : license.spdx_id();
            return new Repository(
                    full_name,
                    description,
                    "NOASSERTION".equals(spdx) ? null : spdx,
                    stargazers_count == null ? 0 : stargazers_count,
                    pushed_at,
                    Boolean.TRUE.equals(archived),
                    html_url);
        }
    }

    private record SearchResult(List<RawRepository> items) {}

    /** Informações públicas, ou nulo se não vierem: são um complemento, não um requisito. */
    Repository repository(String owner, String repository) {
        var answer =
                get(
                        api + "/repos/" + owner + "/" + repository,
                        "application/vnd.github+json",
                        1024 * 1024);
        try {
            return answer.status() == 200
                    ? json.readValue(answer.body(), RawRepository.class).toRepository()
                    : null;
        } catch (JacksonException e) {
            return null;
        }
    }

    /**
     * O tópico {@code claude-skills} é o que melhor separa Skills de exercícios e bibliotecas.
     * Assuntos raros têm poucos repositórios com ele; aí a busca aberta completa a lista.
     */
    List<Repository> searchSkillRepositories(String text) {
        var words = text.replaceAll("[^\\p{L}\\p{N} _.-]", " ").strip();
        var found = new LinkedHashMap<String, Repository>();
        for (var filter :
                List.of(" topic:claude-skills", " claude skill in:name,description,topics")) {
            if (found.size() < 10) {
                search(words + filter).forEach(item -> found.putIfAbsent(item.fullName(), item));
            }
        }
        return List.copyOf(found.values());
    }

    private List<Repository> search(String query) {
        var answer =
                get(
                        api + "/search/repositories?per_page=30&q=" + encode(query),
                        "application/vnd.github+json",
                        5 * 1024 * 1024);
        if (answer.status() != 200) {
            throw unexpected();
        }
        try {
            return json.readValue(answer.body(), SearchResult.class).items().stream()
                    .map(RawRepository::toRepository)
                    .toList();
        } catch (JacksonException e) {
            throw unexpected();
        }
    }

    /** SHA do commit, ou nulo se a referência não existe. */
    String findCommit(String owner, String repository, String reference) {
        var answer =
                get(
                        api
                                + "/repos/"
                                + owner
                                + "/"
                                + repository
                                + "/commits/"
                                + encode(reference),
                        "application/vnd.github.sha",
                        1024);
        if (answer.status() == 404 || answer.status() == 422) {
            return null;
        }
        var sha = new String(answer.body(), StandardCharsets.UTF_8).strip();
        if (answer.status() != 200 || !sha.matches("[0-9a-f]{40}")) {
            throw unexpected();
        }
        return sha;
    }

    List<TreeEntry> tree(String owner, String repository, String commit) {
        var answer =
                get(
                        api
                                + "/repos/"
                                + owner
                                + "/"
                                + repository
                                + "/git/trees/"
                                + commit
                                + "?recursive=1",
                        "application/vnd.github+json",
                        MAX_TREE_BYTES);
        if (answer.status() != 200) {
            throw unexpected();
        }
        try {
            var tree = json.readValue(answer.body(), Tree.class);
            if (tree.truncated() || tree.tree() == null) {
                throw ApiException.rejected(
                        "TOO_LARGE", "O repositório tem arquivos demais para ser analisado.");
            }
            return tree.tree();
        } catch (JacksonException e) {
            LoggerFactory.getLogger(GitHubClient.class)
                    .warn(
                            "Árvore do GitHub em formato inesperado: {}",
                            e.getClass().getSimpleName());
            throw unexpected();
        }
    }

    /** Baixa em paralelo, na ordem pedida, e confere cada arquivo com a árvore do commit. */
    List<byte[]> download(String owner, String repository, String commit, List<TreeEntry> entries) {
        var permits = new Semaphore(PARALLEL_DOWNLOADS);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks = new ArrayList<Future<byte[]>>();
            for (var entry : entries) {
                tasks.add(
                        executor.submit(() -> {
                            permits.acquire();
                            try {
                                return download(owner, repository, commit, entry);
                            } finally {
                                permits.release();
                            }
                        }));
            }
            var contents = new ArrayList<byte[]>();
            for (var task : tasks) {
                contents.add(task.get());
            }
            return contents;
        } catch (ExecutionException e) {
            throw e.getCause() instanceof ApiException known ? known : unexpected();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unexpected();
        }
    }

    private byte[] download(String owner, String repository, String commit, TreeEntry entry) {
        var url = raw + "/" + owner + "/" + repository + "/" + commit + "/" + encode(entry.path());
        var answer = get(url, "*/*", entry.size().intValue());
        if (answer.status() != 200) {
            throw unexpected();
        }
        if (!blobSha(answer.body()).equals(entry.sha())) {
            throw ApiException.rejected(
                    "INTEGRITY",
                    "O arquivo recebido não corresponde ao commit. Nada foi instalado.");
        }
        return answer.body();
    }

    /** Mesmo cálculo do Git para o conteúdo de um arquivo. */
    static String blobSha(byte[] content) {
        var digest = Hashes.digest("SHA-1");
        digest.update(("blob " + content.length + "\0").getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest.digest(content));
    }

    private Answer get(String url, String accept, int maxBytes) {
        var request =
                HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(30))
                        .header("Accept", accept)
                        .header("User-Agent", "ai-workspace")
                        .build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            var remaining = response.headers().firstValue("X-RateLimit-Remaining").orElse("");
            try (var body = response.body()) {
                var status = response.statusCode();
                if (status == 429 || (status == 403 && remaining.equals("0"))) {
                    throw new ApiException(
                            HttpStatus.TOO_MANY_REQUESTS,
                            "RATE_LIMITED",
                            "O GitHub limita consultas sem conta: 60 por hora, e 10 pesquisas por minuto."
                                    + " Tente mais tarde.");
                }
                var bytes = body.readNBytes(maxBytes + 1);
                if (bytes.length > maxBytes && status == 200) {
                    throw ApiException.rejected(
                            "TOO_LARGE", "A resposta do GitHub é grande demais.");
                }
                return new Answer(status, bytes, remaining);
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

    private static String encode(String path) {
        return Stream.of(path.split("/"))
                .map(part -> URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20"))
                .collect(Collectors.joining("/"));
    }

    private static ApiException unexpected() {
        return new ApiException(
                HttpStatus.BAD_GATEWAY,
                "GITHUB_FAILED",
                "O GitHub não respondeu como esperado. Tente de novo.");
    }
}
