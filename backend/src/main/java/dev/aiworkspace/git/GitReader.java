package dev.aiworkspace.git;

import dev.aiworkspace.git.GitRepositoryInspector.Refused;
import dev.aiworkspace.git.GitRepositoryInspector.Safe;
import dev.aiworkspace.git.GitRunner.GitFailure;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Consultas ao histórico. Só comandos de leitura do Git, sempre com diff externo e textconv
 * desligados, porque os dois executam programas escolhidos pelo repositório.
 */
@Service
public class GitReader {

    /** Árvore vazia: o "antes" do primeiro commit. */
    private static final String EMPTY_TREE = "4b825dc642cb6eb9a060e54bf8d69288fbee4904";

    private static final String EMPTY_TREE_SHA256 =
            "6ef19b41225c5369f1c104d45d8d85efa9b057b53b14b4b9b939dd74decc5321";

    private static final List<String> SAFE_DIFF =
            List.of("--no-ext-diff", "--no-textconv", "--no-color", "--ignore-submodules=all");

    /** Separado por NUL, o único caractere que um commit não pode conter. */
    private static final String FORMAT =
            "--format=@%x00%H%x00%P%x00%an%x00%ae%x00%ct%x00%s%x00%b%x00";

    private static final String COMMIT = "@";

    private static final int MAX_FILES = 2_000;
    public static final int MAX_BLOB = 1024 * 1024;

    private final ProjectService projects;
    private final GitRunner git;
    private final GitRepositoryInspector inspector;

    GitReader(ProjectService projects, GitRunner git, GitRepositoryInspector inspector) {
        this.projects = projects;
        this.git = git;
        this.inspector = inspector;
    }

    /**
     * @param prefix caminho do projeto dentro do repositório, vazio ou terminado em barra
     */
    public record Repository(Path project, Safe safe, String prefix) {}

    public enum Change {
        ADDED,
        MODIFIED,
        DELETED,
        RENAMED
    }

    /**
     * @param path relativo ao repositório; {@code oldPath} só existe em renomeações
     */
    public record ChangedFile(Change change, String path, String oldPath) {}

    /**
     * @param files nulo quando não foram pedidos
     */
    public record Commit(
            String hash,
            List<String> parents,
            String author,
            String email,
            Instant date,
            String subject,
            String body,
            List<ChangedFile> files) {}

    public record Branch(
            String name,
            boolean remote,
            boolean current,
            String commit,
            String upstream,
            Instant date) {}

    /** Nulo se não é um repositório. Os outros impedimentos são erros com explicação. */
    public Repository find(String projectId) {
        var project = projects.root(projectId);
        if (!git.available()) {
            throw ApiException.rejected(
                    "GIT_UNAVAILABLE", "O Git não foi encontrado neste computador.");
        }
        try {
            var safe = inspector.inspect(project, projects.authorizedRoot(projectId));
            if (safe == null) {
                return null;
            }
            var relative = safe.workTree().relativize(project).toString().replace('\\', '/');
            return new Repository(project, safe, relative.isEmpty() ? "" : relative + "/");
        } catch (Refused e) {
            throw ApiException.rejected("GIT_REFUSED", e.getMessage());
        } catch (GitFailure | IOException e) {
            throw failed(e);
        }
    }

    public Repository require(String projectId) {
        var repository = find(projectId);
        if (repository == null) {
            throw ApiException.rejected("NOT_REPOSITORY", "O projeto não é um repositório Git.");
        }
        return repository;
    }

    /**
     * Commits do mais novo para o mais antigo.
     *
     * @param range um hash, ou {@code a..b} com dois hashes; nulo é a posição atual
     * @param paths relativos ao projeto; vazio é o projeto inteiro
     * @param since inclusive; nulo para não limitar
     * @param until exclusive; nulo para não limitar
     */
    public List<Commit> log(
            Repository repository,
            String range,
            List<String> paths,
            boolean withFiles,
            Instant since,
            Instant until,
            int skip,
            int limit) {
        if (range == null && head(repository) == null) {
            return List.of();
        }
        var arguments = new ArrayList<>(List.of("log", "-z", FORMAT, "--no-show-signature"));
        arguments.addAll(SAFE_DIFF);
        arguments.add("--max-count=" + limit);
        arguments.add("--skip=" + skip);
        if (withFiles) {
            arguments.addAll(List.of("--name-status", "-M"));
        }
        if (since != null) {
            arguments.add("--since=" + since);
        }
        if (until != null) {
            arguments.add("--until=" + until.minusSeconds(1));
        }
        arguments.add(range == null ? "HEAD" : requireRange(range));
        arguments.add("--");
        arguments.addAll(paths.isEmpty() ? List.of(".") : paths);
        return parseLog(text(repository, arguments), withFiles);
    }

    /** Um commit com os arquivos que mudaram em relação ao primeiro pai. */
    public Commit commit(Repository repository, String hash) {
        var found = log(repository, requireHash(hash), List.of(), false, null, null, 0, 1);
        // Com caminhos, o log simplifica; o commit pedido pode não ser o primeiro da lista.
        var commit =
                found.stream()
                        .filter(item -> item.hash().equals(hash))
                        .findFirst()
                        .orElseGet(() -> {
                            var arguments =
                                    new ArrayList<>(
                                            List.of(
                                                    "log",
                                                    "-z",
                                                    FORMAT,
                                                    "--no-show-signature",
                                                    "--max-count=1"));
                            arguments.addAll(SAFE_DIFF);
                            arguments.addAll(List.of(hash, "--"));
                            return parseLog(text(repository, arguments), false).getFirst();
                        });
        var parent = parentOf(commit);
        return new Commit(
                commit.hash(),
                commit.parents(),
                commit.author(),
                commit.email(),
                commit.date(),
                commit.subject(),
                commit.body(),
                compare(repository, parent, hash, List.of()));
    }

    /** Arquivos diferentes entre duas versões, dentro do projeto. */
    public List<ChangedFile> compare(
            Repository repository, String from, String to, List<String> paths) {
        var arguments = new ArrayList<>(List.of("diff-tree", "-r", "-z", "-M", "--name-status"));
        arguments.addAll(SAFE_DIFF);
        arguments.addAll(List.of(requireHash(from), requireHash(to), "--"));
        arguments.addAll(paths.isEmpty() ? List.of(".") : paths);
        var files = parseFiles(List.of(text(repository, arguments).split("\0")), 0).files();
        return files.size() > MAX_FILES ? files.subList(0, MAX_FILES) : files;
    }

    public static String parentOf(Commit commit) {
        if (!commit.parents().isEmpty()) {
            return commit.parents().getFirst();
        }
        return commit.hash().length() == 40 ? EMPTY_TREE : EMPTY_TREE_SHA256;
    }

    /**
     * Conteúdo de vários arquivos em versões passadas. Os que não existem ou são grandes faltam.
     */
    public Map<String, byte[]> blobs(Repository repository, List<String> names) {
        var usable = names.stream().filter(name -> name.indexOf('\n') < 0).distinct().toList();
        if (usable.isEmpty()) {
            return Map.of();
        }
        usable.forEach(GitReader::requireObjectName);
        var input = (String.join("\n", usable) + "\n").getBytes(StandardCharsets.UTF_8);
        // Primeiro só os tamanhos, para não trazer arquivos enormes.
        var sizes =
                new String(
                                run(
                                        repository,
                                        List.of(
                                                "cat-file",
                                                "--batch-check=%(objecttype) %(objectsize)"),
                                        input),
                                StandardCharsets.UTF_8)
                        .split("\n");
        var wanted = new ArrayList<String>();
        for (var index = 0; index < usable.size() && index < sizes.length; index++) {
            var parts = sizes[index].split(" ");
            if (parts[0].equals("blob") && Long.parseLong(parts[1]) <= MAX_BLOB) {
                wanted.add(usable.get(index));
            }
        }
        if (wanted.isEmpty()) {
            return Map.of();
        }
        var output =
                run(
                        repository,
                        List.of("cat-file", "--batch=%(objectsize)"),
                        (String.join("\n", wanted) + "\n").getBytes(StandardCharsets.UTF_8));
        var result = new HashMap<String, byte[]>();
        var position = 0;
        for (var name : wanted) {
            var end = position;
            while (output[end] != '\n') {
                end++;
            }
            var size =
                    Integer.parseInt(
                            new String(
                                    output, position, end - position, StandardCharsets.US_ASCII));
            var content = new ByteArrayOutputStream();
            content.write(output, end + 1, size);
            result.put(name, content.toByteArray());
            position = end + 1 + size + 1;
        }
        return result;
    }

    /** Hash da posição atual, ou nulo se ainda não há commits. */
    public String head(Repository repository) {
        try {
            var hash =
                    text(repository, List.of("rev-parse", "--verify", "--quiet", "HEAD")).strip();
            return isHash(hash) ? hash : null;
        } catch (ApiException e) {
            return null; // --quiet sai com erro quando não há commit
        }
    }

    public List<Branch> branches(Repository repository) {
        var output =
                text(
                        repository,
                        List.of(
                                "for-each-ref",
                                "--sort=-committerdate",
                                "--format=%(refname)%1f%(objectname)%1f%(upstream)%1f%(committerdate:unix)%1f%(HEAD)%1f%(symref)",
                                "refs/heads",
                                "refs/remotes"));
        var branches = new ArrayList<Branch>();
        for (var line : output.split("\n")) {
            var parts = line.split("\u001f", -1);
            if (parts.length < 6 || !parts[5].isEmpty()) {
                continue; // origin/HEAD é só um apelido
            }
            var remote = parts[0].startsWith("refs/remotes/");
            branches.add(
                    new Branch(
                            shortName(parts[0]),
                            remote,
                            parts[4].equals("*"),
                            parts[1],
                            parts[2].isEmpty() ? null : shortName(parts[2]),
                            parts[3].isEmpty() ? null : instant(parts[3])));
        }
        return branches;
    }

    /** Quando o repositório falou com um remoto pela última vez, ou nulo. */
    Instant lastFetch(Repository repository) {
        var file = repository.safe().gitDirectory().resolve("FETCH_HEAD");
        try {
            return Files.exists(file) ? Files.getLastModifiedTime(file).toInstant() : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** Caminhos versionados, relativos ao repositório. */
    public List<String> tracked(Repository repository, List<String> paths) {
        var arguments = new ArrayList<>(List.of("ls-files", "-z", "--full-name", "--"));
        arguments.addAll(paths);
        return List.of(text(repository, arguments).split("\0")).stream()
                .filter(path -> !path.isEmpty())
                .toList();
    }

    String text(Repository repository, List<String> arguments) {
        return new String(run(repository, arguments, null), StandardCharsets.UTF_8);
    }

    private byte[] run(Repository repository, List<String> arguments, byte[] input) {
        try {
            return git.runIn(
                            repository.project(),
                            repository.safe().gitDirectory(),
                            repository.safe().commonDirectory(),
                            repository.safe().workTree(),
                            arguments,
                            repository.safe().overrides(),
                            input)
                    .readAllBytes();
        } catch (GitFailure | IOException e) {
            throw failed(e);
        }
    }

    // Leitura das saídas
    // ---------------------------------------------------------------------------

    /** Lê por posição: nada escrito em um commit se confunde com o começo de outro. */
    private static List<Commit> parseLog(String output, boolean withFiles) {
        var commits = new ArrayList<Commit>();
        var tokens = List.of(output.split("\0", -1));
        var index = parseFiles(tokens, 0).end();
        while (index + 7 < tokens.size()) {
            var parents = tokens.get(index + 2);
            var files = parseFiles(tokens, index + 8);
            commits.add(
                    new Commit(
                            tokens.get(index + 1),
                            parents.isEmpty() ? List.of() : List.of(parents.split(" ")),
                            tokens.get(index + 3),
                            tokens.get(index + 4),
                            instant(tokens.get(index + 5)),
                            tokens.get(index + 6),
                            tokens.get(index + 7).strip(),
                            withFiles ? files.files() : null));
            index = files.end();
        }
        return commits;
    }

    /** Uma data absurda, que o Git aceita, não pode impedir a leitura das outras. */
    private static Instant instant(String seconds) {
        try {
            var value = Long.parseLong(seconds.strip());
            return Instant.ofEpochSecond(Math.clamp(value, 0, 253_402_300_799L));
        } catch (NumberFormatException e) {
            return Instant.EPOCH;
        }
    }

    /**
     * @param end posição do próximo commit, ou o fim
     */
    private record Parsed(List<ChangedFile> files, int end) {}

    /** {@code M\0caminho\0} ou {@code R100\0antigo\0novo\0}. */
    private static Parsed parseFiles(List<String> tokens, int start) {
        var files = new ArrayList<ChangedFile>();
        for (var index = start; index < tokens.size(); index++) {
            var status = tokens.get(index).strip();
            if (status.equals(COMMIT)) {
                return new Parsed(files, index);
            }
            if (status.isEmpty()
                    || index + ("RC".indexOf(status.charAt(0)) < 0 ? 1 : 2) >= tokens.size()) {
                continue;
            }
            switch (status.charAt(0)) {
                case 'R', 'C' -> {
                    files.add(
                            new ChangedFile(
                                    status.charAt(0) == 'R' ? Change.RENAMED : Change.ADDED,
                                    tokens.get(index + 2),
                                    status.charAt(0) == 'R' ? tokens.get(index + 1) : null));
                    index += 2;
                }
                case 'A' -> files.add(new ChangedFile(Change.ADDED, tokens.get(++index), null));
                case 'D' -> files.add(new ChangedFile(Change.DELETED, tokens.get(++index), null));
                default -> files.add(new ChangedFile(Change.MODIFIED, tokens.get(++index), null));
            }
        }
        return new Parsed(files, tokens.size());
    }

    private static String shortName(String reference) {
        return reference.replaceFirst("^refs/(heads|remotes)/", "");
    }

    // Conferência da entrada
    // -----------------------------------------------------------------------

    public static boolean isHash(String text) {
        return text != null && text.matches("[0-9a-f]{40}|[0-9a-f]{64}");
    }

    static String requireHash(String text) {
        if (!isHash(text)) {
            throw ApiException.rejected("INVALID_VERSION", "Versão inválida.");
        }
        return text;
    }

    private static String requireRange(String text) {
        for (var part : text.split("\\.\\.", -1)) {
            requireHash(part);
        }
        return text;
    }

    /** {@code hash:caminho}, em que o caminho só é procurado dentro da árvore do commit. */
    private static void requireObjectName(String name) {
        var colon = name.indexOf(':');
        if (colon < 0) {
            requireHash(name);
        } else {
            requireHash(name.substring(0, colon));
        }
    }

    private static ApiException failed(Exception cause) {
        LoggerFactory.getLogger(GitReader.class)
                .warn("Consulta ao Git falhou: {}", cause.getMessage());
        return new ApiException(
                HttpStatus.BAD_GATEWAY, "GIT_FAILED", "O Git não respondeu para este repositório.");
    }
}
