package dev.aiworkspace.git;

import dev.aiworkspace.change.ChangeService;
import dev.aiworkspace.git.GitReader.Branch;
import dev.aiworkspace.git.GitReader.ChangedFile;
import dev.aiworkspace.git.GitReader.Commit;
import dev.aiworkspace.git.GitReader.Repository;
import dev.aiworkspace.git.GitStatus.Kind;
import dev.aiworkspace.git.GitStatus.PendingFile;
import dev.aiworkspace.git.GitStatus.State;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.TextDocument;
import dev.aiworkspace.workspace.SafeReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/** O que as telas de Git mostram. Nunca grava no repositório nem acessa a rede. */
@Service
public class GitService {

    private static final int MAX_PENDING = 500;

    private static final List<String> STATUS =
            List.of(
                    "status",
                    "--porcelain=v2",
                    "--branch",
                    "--untracked-files=normal",
                    "--ignore-submodules=all",
                    "--no-renames",
                    "-z",
                    "--",
                    ".");

    private final GitReader git;
    private final SafeReader reader;

    GitService(GitReader git, SafeReader reader) {
        this.git = git;
        this.reader = reader;
    }

    /**
     * @param files textos nulos quando o arquivo não existe na versão ou não dá para mostrar
     */
    public record FileVersions(String before, String after, boolean readable) {}

    record Remote(String name, String url) {}

    record Overview(List<Branch> branches, List<Remote> remotes, List<Commit> unpushed) {}

    GitStatus status(String projectId) {
        Repository repository;
        try {
            repository = git.find(projectId);
            if (repository == null) {
                return GitStatus.without(State.NOT_REPOSITORY, null);
            }
            return parse(git.text(repository, STATUS), repository);
        } catch (ApiException e) {
            var state =
                    switch (e.code()) {
                        case "GIT_UNAVAILABLE" -> State.UNAVAILABLE;
                        case "GIT_REFUSED" -> State.REFUSED;
                        case "GIT_FAILED" -> State.FAILED;
                        default -> throw e;
                    };
            return GitStatus.without(state, e.getBody().getDetail());
        }
    }

    List<Commit> log(String projectId, String branch, String path, int skip, int limit) {
        var repository = git.require(projectId);
        return git.log(
                repository,
                branch == null ? null : resolve(repository, branch),
                path == null ? List.of() : List.of(insideProject(path)),
                false,
                null,
                null,
                skip,
                limit);
    }

    Commit commit(String projectId, String hash) {
        return git.commit(git.require(projectId), hash);
    }

    List<ChangedFile> compare(String projectId, String from, String to) {
        return git.compare(git.require(projectId), from, to, List.of());
    }

    /**
     * Um arquivo em duas versões.
     *
     * @param from hash, ou nulo para "não existia"
     * @param to hash, ou nulo para a versão no disco
     * @param path relativo ao repositório
     */
    public FileVersions file(
            String projectId, String from, String to, String rawOldPath, String rawPath) {
        var path = insideProject(rawPath);
        var oldPath = rawOldPath == null ? null : insideProject(rawOldPath);
        var repository = git.require(projectId);
        var before = from == null ? null : from + ":" + (oldPath == null ? path : oldPath);
        var after = to == null ? null : to + ":" + path;
        var names = new ArrayList<String>();
        if (before != null) {
            names.add(before);
        }
        if (after != null) {
            names.add(after);
        }
        var blobs = git.blobs(repository, names);
        var disk =
                to == null
                        ? reader.readBytes(repository.safe().workTree(), path, GitReader.MAX_BLOB)
                        : null;
        return versions(
                isConfiguration(path)
                        || (oldPath != null && isConfiguration(oldPath))
                        || (disk != null && isConfiguration(realPath(repository, path))),
                before == null ? null : blobs.get(before),
                to == null ? disk : blobs.get(after));
    }

    /** Ajustes e MCP podem ter credenciais, e o Windows aceita o nome em qualquer caixa. */
    private static boolean isConfiguration(String path) {
        return path.matches("(?is)(.*/)?(\\.mcp|\\.claude/settings[^/]*|\\.claude)\\.json");
    }

    /**
     * O nome verdadeiro no disco: um link ou nome curto (SETTIN~1) não esconde o que o arquivo é.
     */
    private static String realPath(Repository repository, String path) {
        try {
            var root = repository.safe().workTree();
            return root.relativize(root.resolve(path).toRealPath()).toString().replace('\\', '/');
        } catch (IOException e) {
            throw ApiException.accessDenied();
        }
    }

    private static FileVersions versions(boolean configuration, byte[] before, byte[] after) {
        var beforeText = text(configuration, before);
        var afterText = text(configuration, after);
        var readable =
                (before == null || beforeText != null)
                        && (after == null || afterText != null)
                        && (before != null || after != null);
        return new FileVersions(
                readable ? beforeText : null, readable ? afterText : null, readable);
    }

    private static String text(boolean configuration, byte[] content) {
        if (content == null) {
            return null;
        }
        var document = TextDocument.decode(content);
        if (document.text().isEmpty() && document.problem() != null) {
            return null;
        }
        return configuration ? ChangeService.maskJson(document.text()) : document.text();
    }

    Overview overview(String projectId) {
        var repository = git.require(projectId);
        var branches = git.branches(repository);
        var current = branches.stream().filter(Branch::current).findFirst();
        var upstream =
                current.map(Branch::upstream)
                        .flatMap(name ->
                                branches.stream()
                                        .filter(branch -> branch.name().equals(name))
                                        .findFirst());
        return new Overview(
                branches,
                repository.safe().remotes().entrySet().stream()
                        .map(remote -> new Remote(remote.getKey(), remote.getValue()))
                        .toList(),
                upstream.isEmpty()
                        ? List.of()
                        : git.log(
                                repository,
                                upstream.get().commit() + ".." + current.orElseThrow().commit(),
                                List.of(),
                                false,
                                null,
                                null,
                                0,
                                100));
    }

    /** Endereços dos remotos, sem credenciais. */
    public Map<String, String> remotes(String projectId) {
        var repository = git.find(projectId);
        return repository == null ? Map.of() : repository.safe().remotes();
    }

    /** O nome só vale se for de uma branch que existe; vira o hash dela. */
    private String resolve(Repository repository, String branch) {
        return git.branches(repository).stream()
                .filter(candidate -> candidate.name().equals(branch))
                .map(Branch::commit)
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("Branch não encontrada."));
    }

    private static String insideProject(String path) {
        var normalized =
                path.replace('\\', '/').replaceAll("/{2,}", "/").replaceAll("(^|/)(\\./)+", "$1");
        if (normalized.startsWith("/")
                || normalized.contains(":")
                || Stream.of(normalized.split("/"))
                        .anyMatch(part -> part.equals("..") || part.equalsIgnoreCase(".git"))) {
            throw ApiException.accessDenied();
        }
        return normalized.isEmpty() ? "." : normalized;
    }

    private GitStatus parse(String output, Repository repository) {
        String branch = null;
        String commit = null;
        String upstream = null;
        var ahead = 0;
        var behind = 0;
        var files = new ArrayList<PendingFile>();
        for (var line : output.split("\0")) {
            if (line.startsWith("# branch.oid ")) {
                var oid = line.substring(13);
                commit = oid.equals("(initial)") ? null : oid;
            } else if (line.startsWith("# branch.head ")) {
                var head = line.substring(14);
                branch = head.equals("(detached)") ? null : head;
            } else if (line.startsWith("# branch.upstream ")) {
                upstream = line.substring(18);
            } else if (line.startsWith("# branch.ab ")) {
                var parts = line.substring(12).split(" ");
                ahead = Integer.parseInt(parts[0].substring(1));
                behind = Integer.parseInt(parts[1].substring(1));
            } else if (!line.isEmpty()) {
                addPending(files, line);
            }
        }
        files.sort(Comparator.comparing(PendingFile::kind).thenComparing(PendingFile::path));
        return new GitStatus(
                State.OK,
                branch,
                commit,
                files.size(),
                files.size() > MAX_PENDING ? List.copyOf(files.subList(0, MAX_PENDING)) : files,
                upstream,
                ahead,
                behind,
                git.lastFetch(repository),
                null);
    }

    /**
     * {@code 1 XY sub mH mI mW hH hI caminho}, {@code u XY … caminho} (10 campos) ou {@code ?
     * caminho}.
     */
    private static void addPending(List<PendingFile> files, String line) {
        switch (line.charAt(0)) {
            case '?' -> files.add(new PendingFile(Kind.UNTRACKED, line.substring(2), false));
            case 'u' -> files.add(new PendingFile(Kind.CONFLICT, line.split(" ", 11)[10], false));
            case '1' -> {
                var parts = line.split(" ", 9);
                var index = parts[1].charAt(0);
                var disk = parts[1].charAt(1);
                var kind =
                        disk == 'D' || (index == 'D' && disk == '.')
                                ? Kind.DELETED
                                : index == 'A' ? Kind.ADDED : Kind.MODIFIED;
                files.add(new PendingFile(kind, parts[8], disk == '.'));
            }
            default -> {}
        }
    }
}
