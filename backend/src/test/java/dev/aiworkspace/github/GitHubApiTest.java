package dev.aiworkspace.github;

import static dev.aiworkspace.TestFiles.write;
import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.aiworkspace.BackendTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

class GitHubApiTest extends BackendTest {

    private static final String ACCOUNT = "ghu_contadeteste0123456789";
    private static final String REPOSITORY = "/api/github/repositories/dona/repo";
    private static final String SHA = "a".repeat(40);

    private record Seen(String url, String authorization, String etag) {}

    private static final Map<String, String> ANSWERS = new ConcurrentHashMap<>();
    private static final Map<String, String> HEADERS = new ConcurrentHashMap<>();
    private static final List<Seen> SEEN = new CopyOnWriteArrayList<>();
    private static volatile int status = 200;
    private static final HttpServer SERVER = start();

    @TempDir Path temp;

    @DynamicPropertySource
    static void github(DynamicPropertyRegistry registry) {
        var url = "http://127.0.0.1:" + SERVER.getAddress().getPort();
        registry.add("app.github-api", () -> url);
        registry.add("app.github-raw", () -> url + "/raw");
    }

    private static HttpServer start() {
        try {
            var server =
                    HttpServer.create(
                            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", GitHubApiTest::answer);
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void answer(HttpExchange exchange) throws IOException {
        var request = exchange.getRequestHeaders();
        var url = exchange.getRequestURI().toString();
        SEEN.add(
                new Seen(
                        url, request.getFirst("Authorization"), request.getFirst("If-None-Match")));
        HEADERS.forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
        var body = ANSWERS.get(exchange.getRequestURI().getPath());
        try (exchange) {
            if (status != 200) {
                exchange.sendResponseHeaders(status, -1);
            } else if (body == null) {
                exchange.sendResponseHeaders(404, -1);
            } else {
                var etag = "\"" + body.hashCode() + "\"";
                exchange.getResponseHeaders().add("ETag", etag);
                if (etag.equals(request.getFirst("If-None-Match"))) {
                    exchange.sendResponseHeaders(304, -1);
                } else {
                    var bytes = body.getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, bytes.length);
                    exchange.getResponseBody().write(bytes);
                }
            }
        }
    }

    @BeforeEach
    void reset() {
        ANSWERS.clear();
        HEADERS.clear();
        SEEN.clear();
        status = 200;
    }

    private HttpResponse<String> ask(String path, String token) throws Exception {
        var request = request(path);
        return send(token == null ? request : request.header("X-GitHub-Token", token));
    }

    private JsonNode read(String path) throws Exception {
        var response = ask(path, ACCOUNT);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return body(response);
    }

    private static String code(HttpResponse<String> response) {
        return body(response).path("code").asString("");
    }

    @Test
    void sendsTheTokenOnlyInTheRequestThatCarriesIt() throws Exception {
        ANSWERS.put("/repos/dona/repo", "{\"name\":\"repo\",\"owner\":{\"login\":\"dona\"}}");
        ask(REPOSITORY, ACCOUNT);
        ask(REPOSITORY, null);
        ask(REPOSITORY, "com espaço");
        assertThat(SEEN)
                .extracting(Seen::authorization)
                .containsExactly("Bearer " + ACCOUNT, null, null);
    }

    @Test
    void neverWritesOrReturnsTheToken() throws Exception {
        ANSWERS.put("/user/repos", "[]");
        var responses =
                ask("/api/github/repositories", ACCOUNT).body()
                        + ask(REPOSITORY + "/pulls", ACCOUNT).body();
        status = 401;
        responses += ask("/api/github/repositories", ACCOUNT).body();
        status = 500;
        responses += ask("/api/github/repositories", ACCOUNT).body();
        assertThat(responses).doesNotContain(ACCOUNT);
        assertThat(Files.readString(Path.of("target/test-backend.log"))).doesNotContain(ACCOUNT);
    }

    @Test
    void asksOnlyWhatChangedAndDoesNotMixAccounts() throws Exception {
        ANSWERS.put("/repos/dona/cache/branches", "[]");
        read("/api/github/repositories/dona/cache/branches");
        read("/api/github/repositories/dona/cache/branches");
        ask("/api/github/repositories/dona/cache/branches", "ghu_outraconta");
        assertThat(SEEN.get(0).etag()).isNull();
        assertThat(SEEN.get(1).etag()).isNotNull();
        assertThat(SEEN.get(2).etag()).isNull();
    }

    @Test
    void listsPullRequestsWithStateAndPages() throws Exception {
        HEADERS.put("Link", "<https://api.github.com/x?page=2>; rel=\"next\"");
        HEADERS.put("X-RateLimit-Limit", "5000");
        HEADERS.put("X-RateLimit-Remaining", "4990");
        HEADERS.put("X-RateLimit-Reset", "1800000000");
        ANSWERS.put(
                "/repos/dona/repo/pulls",
                """
                [
                  {"id":1,"number":7,"title":"Um","state":"closed","merged_at":"2026-01-01T00:00:00Z",
                   "user":{"login":"ana"},"created_at":"2026-01-01T00:00:00Z",
                   "html_url":"https://github.com/dona/repo/pull/7",
                   "head":{"ref":"feat/x","sha":"%s"},"base":{"ref":"main"}},
                  {"id":2,"number":8,"title":"Dois","state":"open","draft":true,"merged_at":null,"user":null}
                ]
                """
                        .formatted(SHA));
        var page = read(REPOSITORY + "/pulls?state=all&page=2");
        assertThat(SEEN.getFirst().url()).contains("state=all").contains("page=2");
        assertThat(page.at("/items/0/state").asString()).isEqualTo("MERGED");
        assertThat(page.at("/items/0/detail").asString()).isEqualTo("feat/x para main");
        assertThat(page.at("/items/1/state").asString()).isEqualTo("DRAFT");
        assertThat(page.at("/items/1/author").asString()).isEmpty();
        assertThat(page.get("more").asBoolean()).isTrue();
        assertThat(page.at("/limit/remaining").asInt()).isEqualTo(4990);
    }

    @Test
    void leavesPullRequestsOutOfIssues() throws Exception {
        ANSWERS.put(
                "/repos/dona/repo/issues",
                """
                [{"id":1,"number":1,"title":"Bug","state":"open","labels":[{"name":"erro"}]},
                 {"id":2,"number":2,"title":"PR","state":"open","pull_request":{}}]
                """);
        var items = read(REPOSITORY + "/issues").get("items");
        assertThat(items).hasSize(1);
        assertThat(items.at("/0/detail").asString()).isEqualTo("erro");
    }

    @Test
    void joinsChecksAndStatuses() throws Exception {
        ANSWERS.put(
                "/repos/dona/repo/commits/" + SHA + "/check-runs",
                """
                {"check_runs":[
                  {"id":1,"name":"build","status":"completed","conclusion":"success"},
                  {"id":2,"name":"e2e","status":"in_progress","conclusion":null},
                  {"id":3,"name":"novo","status":"completed","conclusion":"timed_out"}]}
                """);
        ANSWERS.put(
                "/repos/dona/repo/commits/" + SHA + "/status",
                "{\"statuses\":[{\"id\":4,\"context\":\"ci\",\"state\":\"error\"}]}");
        var items = read(REPOSITORY + "/checks?sha=" + SHA).get("items");
        assertThat(items.valueStream().map(item -> item.get("state").asString()))
                .containsExactly("SUCCESS", "PENDING", "FAILURE", "FAILURE");
    }

    @Test
    void listsCommitsBranchesReleasesAndRuns() throws Exception {
        ANSWERS.put(
                "/repos/dona/repo/commits",
                "[{\"sha\":\"%s\",\"commit\":{\"message\":\"Título\\n\\nCorpo\",\"author\":{\"name\":\"Ana\"}},\"author\":null}]"
                        .formatted(SHA));
        ANSWERS.put(
                "/repos/dona/repo/branches",
                "[{\"name\":\"feat/ção\",\"protected\":true,\"commit\":{\"sha\":\"%s\"}}]"
                        .formatted(SHA));
        ANSWERS.put(
                "/repos/dona/repo/releases",
                "[{\"id\":1,\"tag_name\":\"v1\",\"prerelease\":true}]");
        ANSWERS.put(
                "/repos/dona/repo/actions/runs",
                "{\"workflow_runs\":[{\"id\":1,\"name\":\"CI\",\"status\":\"queued\"}]}");
        var commit = read(REPOSITORY + "/commits?branch=feat/x%26y").at("/items/0");
        assertThat(commit.get("title").asString()).isEqualTo("Título");
        assertThat(commit.get("author").asString()).isEqualTo("Ana");
        assertThat(SEEN.getFirst().url()).endsWith("&sha=feat%2Fx%26y");
        var branch = read(REPOSITORY + "/branches").at("/items/0");
        assertThat(branch.get("state").asString()).isEqualTo("PROTECTED");
        assertThat(branch.get("url").asString()).endsWith("/tree/feat/%C3%A7%C3%A3o");
        var release = read(REPOSITORY + "/releases").at("/items/0");
        assertThat(release.get("state").asString()).isEqualTo("PRERELEASE");
        assertThat(release.get("title").asString()).isEqualTo("v1");
        assertThat(read(REPOSITORY + "/runs").at("/items/0/state").asString()).isEqualTo("PENDING");
    }

    @Test
    void explainsEachFailure() throws Exception {
        assertThat(code(ask(REPOSITORY, ACCOUNT))).isEqualTo("NOT_FOUND");
        assertThat(code(ask("/api/github/repositories", null))).isEqualTo("GITHUB_LOGIN");
        status = 401;
        assertThat(code(ask(REPOSITORY, ACCOUNT))).isEqualTo("GITHUB_LOGIN");
        status = 403;
        assertThat(code(ask(REPOSITORY, ACCOUNT))).isEqualTo("GITHUB_FORBIDDEN");
        HEADERS.put("Retry-After", "60");
        assertThat(code(ask(REPOSITORY, ACCOUNT))).isEqualTo("RATE_LIMITED");
        HEADERS.clear();
        HEADERS.put("X-RateLimit-Remaining", "0");
        HEADERS.put("X-RateLimit-Reset", "1800000000");
        assertThat(body(ask(REPOSITORY, ACCOUNT)).get("detail").asString()).contains("volta às");
        HEADERS.clear();
        status = 500;
        assertThat(code(ask(REPOSITORY, ACCOUNT))).isEqualTo("GITHUB_FAILED");
    }

    @Test
    void doesNotFollowRedirectsWithTheToken() throws Exception {
        status = 301;
        HEADERS.put("Location", "/roubo");
        assertThat(code(ask(REPOSITORY, ACCOUNT))).isEqualTo("NOT_FOUND");
        assertThat(SEEN).extracting(Seen::url).noneMatch(url -> url.contains("roubo"));
    }

    @Test
    void refusesNamesThatWouldChangeTheAddress() throws Exception {
        for (var path :
                List.of(
                        "/api/github/repositories/dona/..",
                        "/api/github/repositories/dona/a%3Fb",
                        "/api/github/repositories/do%40na/repo",
                        REPOSITORY + "/checks?sha=../../user",
                        REPOSITORY + "/pulls?state=open%26x",
                        REPOSITORY + "/pulls?page=0")) {
            assertThat(ask(path, ACCOUNT).statusCode()).as(path).isBetween(400, 422);
        }
        assertThat(SEEN).isEmpty();
    }

    @Test
    void searchesSkillsAndPointsToTheDefaultBranch() throws Exception {
        ANSWERS.put(
                "/search/code",
                """
                {"items":[
                  {"name":"SKILL.md","path":"skills/deploy app/SKILL.md","repository":{"full_name":"dona/repo"}},
                  {"name":"MY-SKILL.md","path":"MY-SKILL.md","repository":{"full_name":"dona/repo"}}]}
                """);
        var found = read("/api/github/skills?query=sql%20repo:x");
        assertThat(found).hasSize(1);
        assertThat(found.at("/0/url").asString())
                .isEqualTo("https://github.com/dona/repo/tree/HEAD/skills/deploy%20app");
        assertThat(SEEN.getFirst().url()).contains("filename%3ASKILL.md").doesNotContain("repo%3A");
        assertThat(code(ask("/api/github/skills?query=x", null))).isEqualTo("GITHUB_LOGIN");
    }

    @Test
    void downloadsPrivateFilesFromTheApiWithTheAccount() throws Exception {
        var text = "# Privada\n";
        var digest = dev.aiworkspace.shared.Hashes.digest("SHA-1");
        digest.update(("blob " + text.length() + "\0" + text).getBytes(StandardCharsets.UTF_8));
        var blob = java.util.HexFormat.of().formatHex(digest.digest());
        ANSWERS.put("/repos/dona/repo/commits/HEAD", SHA);
        ANSWERS.put(
                "/repos/dona/repo/git/trees/" + SHA,
                "{\"truncated\":false,\"tree\":[{\"path\":\"s/SKILL.md\",\"mode\":\"100644\",\"type\":\"blob\",\"sha\":\"%s\",\"size\":%d}]}"
                        .formatted(blob, text.length()));
        ANSWERS.put("/repos/dona/repo/git/blobs/" + blob, text);
        var project = addProject(Files.createDirectory(temp.toRealPath().resolve("app")));
        var opened =
                body(
                        postAs(
                                "/api/imports",
                                Map.of("kind", "SKILL", "url", "https://github.com/dona/repo")));
        var prepared =
                body(
                        postAs(
                                "/api/imports/" + opened.get("id").asString() + "/prepare",
                                Map.of("path", "s", "scope", "PROJECT", "projectId", project)));
        assertThat(prepared.get("changeId").isNull()).isFalse();
        assertThat(SEEN).allMatch(seen -> ("Bearer " + ACCOUNT).equals(seen.authorization()));
        assertThat(SEEN).noneMatch(seen -> seen.url().startsWith("/raw"));
    }

    private HttpResponse<String> postAs(String path, Object body) throws Exception {
        var response =
                send(
                        request(path)
                                .header("X-GitHub-Token", ACCOUNT)
                                .header("Content-Type", "application/json")
                                .POST(
                                        java.net.http.HttpRequest.BodyPublishers.ofString(
                                                JSON.writeValueAsString(body))));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return response;
    }

    @Test
    void findsTheRepositoriesOfAProject() throws Exception {
        var project = Files.createDirectory(temp.toRealPath().resolve("git"));
        Files.createDirectories(project.resolve(".git/objects"));
        Files.createDirectories(project.resolve(".git/refs"));
        write(project.resolve(".git/HEAD"), "ref: refs/heads/main\n");
        write(
                project.resolve(".git/config"),
                """
                [core]
                	repositoryformatversion = 0
                [remote "copia"]
                	url = https://github.com/outra/repo
                [remote "origin"]
                	url = git@github.com:dona/repo.git
                [remote "gitlab"]
                	url = https://gitlab.com/dona/repo.git
                """);
        var remotes = get("/api/projects/" + addProject(project) + "/github");
        assertThat(remotes.valueStream().map(item -> item.get("owner").asString()))
                .containsExactly("dona", "outra");
        assertThat(SEEN).isEmpty();
    }

    @Test
    void recognizesTheAddressesGitAccepts() {
        for (var url :
                List.of(
                        "https://github.com/dona/repo",
                        "https://github.com/dona/repo.git",
                        "https://ana:segredo@github.com/dona/repo.git/",
                        "http://www.github.com/dona/repo",
                        "git@github.com:dona/repo.git",
                        "ssh://git@github.com:22/dona/repo.git",
                        "ssh://git@ssh.github.com:443/dona/repo.git")) {
            assertThat(RepositoryName.ofRemote(url))
                    .as(url)
                    .contains(new RepositoryName("dona", "repo"));
        }
        for (var url :
                List.of(
                        "https://github.com.mal.dev/dona/repo",
                        "https://mal.dev/github.com/dona/repo",
                        "https://mal.dev/@github.com/dona/repo",
                        "https://github.com/dona/..",
                        "https://github.com/dona",
                        "C:/github.com/dona/repo",
                        "../repo")) {
            assertThat(RepositoryName.ofRemote(url)).as(url).isEmpty();
        }
    }
}
