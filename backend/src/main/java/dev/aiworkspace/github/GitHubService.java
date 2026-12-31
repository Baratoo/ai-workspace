package dev.aiworkspace.github;

import dev.aiworkspace.git.GitService;
import dev.aiworkspace.github.GitHubApi.Answer;
import dev.aiworkspace.github.GitHubApi.Limit;
import dev.aiworkspace.shared.ApiException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Consultas ao GitHub, só leitura. Tudo chega à tela no mesmo formato de lista. */
@Service
class GitHubService {

    private static final int PAGE = 30;
    private static final int MAX_BYTES = 5 * 1024 * 1024;

    private final GitHubApi api;
    private final GitService git;
    private final JsonMapper json;

    GitHubService(GitHubApi api, GitService git, JsonMapper json) {
        this.api = api;
        this.git = git;
        this.json = json;
    }

    enum State {
        OPEN,
        DRAFT,
        MERGED,
        CLOSED,
        PRERELEASE,
        PUBLISHED,
        PROTECTED,
        PENDING,
        SUCCESS,
        FAILURE,
        CANCELLED,
        SKIPPED,
        ACTION_REQUIRED
    }

    /**
     * @param label número, tag ou hash curto
     * @param detail o que muda conforme a lista: branches de um PR, etiquetas, evento
     * @param sha commit a que se refere, quando há
     */
    record Entry(
            String id,
            String label,
            String title,
            String author,
            String date,
            State state,
            String detail,
            String url,
            String sha) {}

    record Page(List<Entry> items, boolean more, Limit limit) {}

    record Repository(
            String owner,
            String name,
            String description,
            boolean isPrivate,
            boolean archived,
            String defaultBranch,
            String pushedAt,
            String url) {}

    record Repositories(List<Repository> items, boolean more, Limit limit) {}

    record Remote(String remote, String owner, String name) {}

    record SkillFile(String repository, String path, String url) {}

    /** Repositórios do GitHub ligados à pasta; {@code origin} vem primeiro. */
    List<Remote> remotes(String projectId) {
        var found = new LinkedHashMap<RepositoryName, Remote>();
        git.remotes(projectId).entrySet().stream()
                .sorted(java.util.Comparator.comparing(entry -> !entry.getKey().equals("origin")))
                .forEach(entry ->
                        RepositoryName.ofRemote(entry.getValue())
                                .ifPresent(name ->
                                        found.putIfAbsent(
                                                name,
                                                new Remote(
                                                        entry.getKey(),
                                                        name.owner(),
                                                        name.name()))));
        return List.copyOf(found.values());
    }

    Repositories repositories(int page) {
        requireAccount();
        var answer = get("/user/repos?sort=pushed" + paging(page));
        return new Repositories(
                map(read(answer), GitHubService::repository), answer.more(), answer.limit());
    }

    Repository repository(RepositoryName name) {
        return repository(read(get(name.path())));
    }

    Page pulls(RepositoryName name, String state, int page) {
        return page(
                name.path() + "/pulls?state=" + state(state) + paging(page),
                node ->
                        entry(
                                node,
                                "#" + node.path("number").asInt(),
                                node.path("title"),
                                node.path("user").path("login"),
                                node.path("created_at"),
                                !text(node.path("merged_at")).isEmpty()
                                        ? State.MERGED
                                        : openOrClosed(node),
                                text(node.path("head").path("ref"))
                                        + " para "
                                        + text(node.path("base").path("ref")),
                                text(node.path("head").path("sha"))));
    }

    /** A API devolve PRs junto com issues; eles têm lista própria e saem daqui. */
    Page issues(RepositoryName name, String state, int page) {
        var answer = get(name.path() + "/issues?state=" + state(state) + paging(page));
        var items = new ArrayList<Entry>();
        for (var node : read(answer)) {
            if (!node.has("pull_request")) {
                items.add(
                        entry(
                                node,
                                "#" + node.path("number").asInt(),
                                node.path("title"),
                                node.path("user").path("login"),
                                node.path("created_at"),
                                openOrClosed(node),
                                String.join(
                                        ", ",
                                        node.path("labels")
                                                .valueStream()
                                                .map(label -> text(label.path("name")))
                                                .toList()),
                                null));
            }
        }
        return new Page(items, answer.more(), answer.limit());
    }

    Page commits(RepositoryName name, String branch, int page) {
        var filter = branch == null || branch.isBlank() ? "" : "&sha=" + GitHubApi.encode(branch);
        return page(
                name.path() + "/commits?per_page=" + PAGE + "&page=" + page + filter,
                node -> {
                    var commit = node.path("commit");
                    var sha = text(node.path("sha"));
                    var login = text(node.path("author").path("login"));
                    return new Entry(
                            sha,
                            sha.substring(0, Math.min(7, sha.length())),
                            text(commit.path("message")).lines().findFirst().orElse(""),
                            login.isEmpty() ? text(commit.path("author").path("name")) : login,
                            text(commit.path("author").path("date")),
                            null,
                            null,
                            text(node.path("html_url")),
                            sha);
                });
    }

    Page branches(RepositoryName name, int page) {
        return page(
                name.path() + "/branches?per_page=" + PAGE + "&page=" + page,
                node -> {
                    var branch = text(node.path("name"));
                    var sha = text(node.path("commit").path("sha"));
                    return new Entry(
                            branch,
                            sha.substring(0, Math.min(7, sha.length())),
                            branch,
                            null,
                            null,
                            node.path("protected").asBoolean(false) ? State.PROTECTED : null,
                            null,
                            "https://github.com/"
                                    + name.owner()
                                    + "/"
                                    + name.name()
                                    + "/tree/"
                                    + GitHubApi.encodePath(branch),
                            sha);
                });
    }

    Page releases(RepositoryName name, int page) {
        return page(
                name.path() + "/releases?per_page=" + PAGE + "&page=" + page,
                node -> {
                    var tag = text(node.path("tag_name"));
                    var title = text(node.path("name"));
                    return new Entry(
                            text(node.path("id")),
                            tag,
                            title.isEmpty() ? tag : title,
                            text(node.path("author").path("login")),
                            text(node.path("published_at")),
                            node.path("draft").asBoolean(false)
                                    ? State.DRAFT
                                    : node.path("prerelease").asBoolean(false)
                                            ? State.PRERELEASE
                                            : State.PUBLISHED,
                            null,
                            text(node.path("html_url")),
                            null);
                });
    }

    Page runs(RepositoryName name, int page) {
        var answer = get(name.path() + "/actions/runs?per_page=" + PAGE + "&page=" + page);
        return new Page(
                map(
                        read(answer).path("workflow_runs"),
                        node ->
                                new Entry(
                                        text(node.path("id")),
                                        text(node.path("name")),
                                        text(node.path("display_title")),
                                        text(node.path("actor").path("login")),
                                        text(node.path("created_at")),
                                        result(node),
                                        text(node.path("head_branch")),
                                        text(node.path("html_url")),
                                        text(node.path("head_sha")))),
                answer.more(),
                answer.limit());
    }

    /** Verificações de um commit: as do Actions e de outros aplicativos, e os avisos antigos. */
    Page checks(RepositoryName name, String sha) {
        if (!sha.matches("[0-9a-f]{40}")) {
            throw ApiException.rejected("INVALID_COMMIT", "O commit é inválido.");
        }
        var commit = name.path() + "/commits/" + sha;
        var runs = get(commit + "/check-runs?per_page=100");
        var statuses = get(commit + "/status?per_page=100");
        var items =
                new ArrayList<>(
                        map(
                                read(runs).path("check_runs"),
                                node ->
                                        check(
                                                text(node.path("id")),
                                                text(node.path("name")),
                                                result(node),
                                                text(node.path("html_url")))));
        items.addAll(
                map(
                        read(statuses).path("statuses"),
                        node ->
                                check(
                                        text(node.path("id")),
                                        text(node.path("context")),
                                        switch (text(node.path("state"))) {
                                            case "success" -> State.SUCCESS;
                                            case "pending" -> State.PENDING;
                                            default -> State.FAILURE;
                                        },
                                        text(node.path("target_url")))));
        return new Page(items, runs.more() || statuses.more(), statuses.limit());
    }

    /** Procura arquivos SKILL.md pelo conteúdo. O GitHub só aceita esta pesquisa com conta. */
    List<SkillFile> searchSkills(String text) {
        requireAccount();
        var words = text.replaceAll("[^\\p{L}\\p{N} _.-]", " ").strip();
        if (words.isEmpty()) {
            return List.of();
        }
        var answer =
                get("/search/code?per_page=50&q=" + GitHubApi.encode(words + " filename:SKILL.md"));
        return read(answer)
                .path("items")
                .valueStream()
                .filter(node -> text(node.path("name")).equals("SKILL.md"))
                .map(node -> {
                    var repository = text(node.path("repository").path("full_name"));
                    var path = text(node.path("path"));
                    var folder = path.substring(0, Math.max(0, path.lastIndexOf('/')));
                    // HEAD acompanha o branch padrão, e assim a Skill recebe atualizações.
                    return new SkillFile(
                            repository,
                            folder,
                            "https://github.com/"
                                    + repository
                                    + "/tree/HEAD"
                                    + (folder.isEmpty() ? "" : "/" + GitHubApi.encodePath(folder)));
                })
                .toList();
    }

    // Leitura
    // --------------------------------------------------------------------------------------

    private Answer get(String path) {
        var answer = api.get(path, GitHubApi.JSON, MAX_BYTES);
        return switch (answer.status()) {
            case 200 -> answer;
            case 404 ->
                    throw ApiException.notFound(
                            "O GitHub não encontrou este repositório. Se for privado, conecte a conta"
                                    + " e instale o GitHub App nele.");
            case 301, 302, 307, 308 ->
                    throw ApiException.notFound(
                            "Este repositório mudou de nome ou de dono. Atualize o endereço remoto"
                                    + " do projeto.");
            // Um repositório sem commits responde 409 à lista de commits.
            case 409 ->
                    throw ApiException.conflict("EMPTY_REPOSITORY", "O repositório está vazio.");
            case 422 ->
                    throw ApiException.rejected(
                            "GITHUB_REJECTED", "O GitHub não aceitou esta consulta.");
            default -> throw GitHubApi.unexpected();
        };
    }

    private JsonNode read(Answer answer) {
        try {
            return json.readTree(answer.body());
        } catch (JacksonException e) {
            throw GitHubApi.unexpected();
        }
    }

    private Page page(String path, Function<JsonNode, Entry> convert) {
        var answer = get(path);
        return new Page(map(read(answer), convert), answer.more(), answer.limit());
    }

    private static <T> List<T> map(JsonNode list, Function<JsonNode, T> convert) {
        if (!list.isArray()) {
            throw GitHubApi.unexpected();
        }
        return list.valueStream().map(convert).toList();
    }

    private static Entry entry(
            JsonNode node,
            String label,
            JsonNode title,
            JsonNode author,
            JsonNode date,
            State state,
            String detail,
            String sha) {
        return new Entry(
                text(node.path("id")),
                label,
                text(title),
                text(author),
                text(date),
                state,
                detail,
                text(node.path("html_url")),
                sha);
    }

    private static Entry check(String id, String name, State state, String url) {
        return new Entry(id, null, name, null, null, state, null, url, null);
    }

    private static Repository repository(JsonNode node) {
        return new Repository(
                text(node.path("owner").path("login")),
                text(node.path("name")),
                text(node.path("description")),
                node.path("private").asBoolean(false),
                node.path("archived").asBoolean(false),
                text(node.path("default_branch")),
                text(node.path("pushed_at")),
                text(node.path("html_url")));
    }

    private static State openOrClosed(JsonNode node) {
        return text(node.path("state")).equals("closed")
                ? State.CLOSED
                : node.path("draft").asBoolean(false) ? State.DRAFT : State.OPEN;
    }

    private static State result(JsonNode node) {
        if (!text(node.path("status")).equals("completed")) {
            return State.PENDING;
        }
        return switch (text(node.path("conclusion"))) {
            case "success" -> State.SUCCESS;
            case "neutral", "skipped", "stale" -> State.SKIPPED;
            case "cancelled" -> State.CANCELLED;
            case "action_required" -> State.ACTION_REQUIRED;
            default -> State.FAILURE;
        };
    }

    /** Nulo e ausente viram texto vazio; números viram texto. */
    private static String text(JsonNode node) {
        return node.isMissingNode() || node.isNull() ? "" : node.asString("");
    }

    private static String state(String state) {
        return switch (state) {
            case "open", "closed", "all" -> state;
            default -> throw ApiException.rejected("INVALID_STATE", "Situação inválida.");
        };
    }

    private static String paging(int page) {
        return "&per_page=" + PAGE + "&page=" + page;
    }

    private static void requireAccount() {
        if (GitHubToken.current() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN, "GITHUB_LOGIN", "Conecte a conta do GitHub para isto.");
        }
    }
}
