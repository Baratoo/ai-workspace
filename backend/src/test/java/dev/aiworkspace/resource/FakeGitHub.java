package dev.aiworkspace.resource;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** Imita as três rotas do GitHub que o aplicativo usa, com conteúdo controlado pelo teste. */
public final class FakeGitHub {

    static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";

    private record Entry(String mode, String type, String sha, long size) {}

    private final HttpServer server;
    private final Map<String, Entry> tree = new LinkedHashMap<>();
    private final Map<String, byte[]> contents = new HashMap<>();
    final List<String> requests = new ArrayList<>();

    /** Versões já publicadas, para testar atualizações. */
    private final Map<String, byte[]> oldTrees = new HashMap<>();

    private final Map<String, Map<String, byte[]>> oldContents = new HashMap<>();
    String head = COMMIT;
    String branch = "main";
    boolean truncated;
    boolean rateLimited;

    FakeGitHub() {
        try {
            server =
                    HttpServer.create(
                            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext(
                "/",
                exchange -> {
                    var path = exchange.getRequestURI().getPath();
                    synchronized (requests) {
                        requests.add(path);
                    }
                    var answer = answer(path);
                    if (rateLimited) {
                        exchange.getResponseHeaders().add("X-RateLimit-Remaining", "0");
                        exchange.sendResponseHeaders(403, -1);
                    } else if (answer == null) {
                        exchange.sendResponseHeaders(404, -1);
                    } else {
                        exchange.sendResponseHeaders(200, answer.length == 0 ? -1 : answer.length);
                        exchange.getResponseBody().write(answer);
                    }
                    exchange.close();
                });
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void reset() {
        tree.clear();
        contents.clear();
        requests.clear();
        oldTrees.clear();
        oldContents.clear();
        head = COMMIT;
        branch = "main";
        truncated = false;
        rateLimited = false;
    }

    /** O que foi montado até aqui vira o commit antigo; daqui em diante, muda o novo. */
    void publish(String newCommit) {
        oldTrees.put(head, treeJson());
        oldContents.put(head, new HashMap<>(contents));
        head = newCommit;
    }

    void delete(String path) {
        tree.remove(path);
        contents.remove(path);
    }

    FakeGitHub file(String path, String text) {
        return file(path, text.getBytes(StandardCharsets.UTF_8));
    }

    FakeGitHub file(String path, byte[] content) {
        tree.put(path, new Entry("100644", "blob", GitHubClient.blobSha(content), content.length));
        contents.put(path, content);
        return this;
    }

    FakeGitHub entry(String path, String mode, String type) {
        tree.put(path, new Entry(mode, type, "a".repeat(40), 5));
        return this;
    }

    /** O conteúdo entregue não é o que a árvore do commit descreve. */
    void tamper(String path, String text) {
        contents.put(path, text.getBytes(StandardCharsets.UTF_8));
    }

    private byte[] answer(String path) {
        if (path.equals("/repos/dona/repo/commits/" + branch)
                || path.equals("/repos/dona/repo/commits/HEAD")) {
            return head.getBytes(StandardCharsets.UTF_8);
        }
        if (path.equals("/repos/dona/repo/git/trees/" + head)) {
            return treeJson();
        }
        if (path.startsWith("/repos/dona/repo/git/trees/")) {
            return oldTrees.get(path.substring("/repos/dona/repo/git/trees/".length()));
        }
        if (path.equals("/repos/dona/repo")) {
            return JsonMapper.shared().writeValueAsBytes(repository());
        }
        if (path.equals("/search/repositories")) {
            return JsonMapper.shared()
                    .writeValueAsBytes(Map.of("total_count", 1, "items", List.of(repository())));
        }
        for (var old : oldContents.entrySet()) {
            var prefix = "/dona/repo/" + old.getKey() + "/";
            if (path.startsWith(prefix)) {
                return old.getValue().get(path.substring(prefix.length()));
            }
        }
        var raw = "/dona/repo/" + head + "/";
        return path.startsWith(raw) ? contents.get(path.substring(raw.length())) : null;
    }

    private static Map<String, Object> repository() {
        return Map.of(
                "full_name", "dona/repo",
                "description", "Coleção de Skills",
                "license", Map.of("spdx_id", "MIT"),
                "stargazers_count", 42,
                "pushed_at", "2026-12-01T00:00:00Z",
                "archived", false,
                "html_url", "https://github.com/dona/repo");
    }

    private byte[] treeJson() {
        // Como no GitHub real: pastas também aparecem, sem "size", e há campos extras.
        var folder =
                Map.<String, Object>of(
                        "path", "pasta", "mode", "040000", "type", "tree", "sha", "b", "url", "u");
        var entries =
                tree.entrySet().stream()
                        .map(item ->
                                Map.of(
                                        "path", item.getKey(),
                                        "mode", item.getValue().mode(),
                                        "type", item.getValue().type(),
                                        "sha", item.getValue().sha(),
                                        "size", item.getValue().size()))
                        .toList();
        var all = new ArrayList<Object>(entries);
        all.add(folder);
        return JsonMapper.shared()
                .writeValueAsBytes(Map.of("sha", head, "tree", all, "truncated", truncated));
    }
}
