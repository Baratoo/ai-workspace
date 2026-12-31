package dev.aiworkspace.history;

import dev.aiworkspace.change.OperationRepository;
import dev.aiworkspace.change.OperationRepository.Operation;
import dev.aiworkspace.git.GitReader;
import dev.aiworkspace.git.GitReader.Commit;
import dev.aiworkspace.git.GitReader.Repository;
import dev.aiworkspace.history.AiChange.Kind;
import dev.aiworkspace.project.Project;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Junta commits, operações do aplicativo e mudanças locais em uma ordem só. */
@Service
class TimelineService {

    private static final org.slf4j.Logger LOG =
            org.slf4j.LoggerFactory.getLogger(TimelineService.class);

    enum Type {
        COMMIT,
        OPERATION,
        LOCAL
    }

    /**
     * @param changes mudanças no ambiente de IA; vazio em um commit só de código
     * @param commit hash, em commits
     * @param operationId em operações do aplicativo
     * @param localId em mudanças locais; {@code at} é quando o aplicativo percebeu
     */
    record Entry(
            Type type,
            String projectId,
            String projectName,
            Instant at,
            String title,
            String author,
            String commit,
            String operationId,
            boolean undone,
            Long localId,
            List<AiChange> changes) {}

    /**
     * @param problems projetos que não puderam ser lidos, com o motivo
     */
    record Timeline(List<Entry> entries, boolean more, List<String> problems) {}

    record Filter(
            String projectId,
            Instant from,
            Instant before,
            Set<Kind> kinds,
            boolean code,
            int limit) {}

    private final ProjectService projects;
    private final GitReader git;
    private final OperationRepository operations;
    private final LocalHistory local;

    TimelineService(
            ProjectService projects,
            GitReader git,
            OperationRepository operations,
            LocalHistory local) {
        this.projects = projects;
        this.git = git;
        this.operations = operations;
        this.local = local;
    }

    Timeline read(Filter filter) {
        var selected =
                projects.all().stream()
                        .filter(project ->
                                filter.projectId() == null
                                        || project.id().equals(filter.projectId()))
                        .toList();
        var entries = new ArrayList<Entry>();
        var problems = new ArrayList<String>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks = new ArrayList<Future<List<Entry>>>();
            for (var project : selected) {
                tasks.add(executor.submit(() -> ofProject(project, filter)));
            }
            for (var index = 0; index < tasks.size(); index++) {
                try {
                    entries.addAll(tasks.get(index).get());
                } catch (ExecutionException e) {
                    // Um repositório com dados estranhos não pode esconder os outros.
                    if (!(e.getCause() instanceof ApiException)) {
                        LOG.warn("Histórico de um projeto não pôde ser lido", e.getCause());
                    }
                    problems.add(
                            selected.get(index).name()
                                    + ": "
                                    + (e.getCause() instanceof ApiException known
                                            ? known.getBody().getDetail()
                                            : "o histórico não pôde ser lido."));
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (filter.projectId() == null) {
            local.observe(null);
            entries.addAll(localEntries(null, null, filter));
        }
        entries.addAll(operationEntries(selected, filter));

        var visible =
                entries.stream()
                        .filter(entry -> matches(entry, filter))
                        .sorted(Comparator.comparing(Entry::at).reversed())
                        .toList();
        var more = visible.size() > filter.limit();
        return new Timeline(more ? visible.subList(0, filter.limit()) : visible, more, problems);
    }

    private List<Entry> ofProject(Project project, Filter filter) {
        local.observe(project.id());
        var entries = new ArrayList<>(localEntries(project.id(), project.name(), filter));
        var repository = git.find(project.id());
        if (repository != null) {
            entries.addAll(commits(project, repository, filter));
        }
        return entries;
    }

    private List<Entry> commits(Project project, Repository repository, Filter filter) {
        var limit = filter.limit() + 1;
        var ai =
                git.log(
                        repository,
                        null,
                        EnvironmentDiff.PATHS,
                        true,
                        filter.from(),
                        filter.before(),
                        0,
                        limit);
        var names = new ArrayList<String>();
        ai.forEach(commit ->
                names.addAll(
                        EnvironmentDiff.names(
                                commit.files(),
                                repository.prefix(),
                                GitReader.parentOf(commit),
                                commit.hash())));
        var blobs = git.blobs(repository, names);
        var entries = new ArrayList<Entry>();
        for (var commit : ai) {
            var changes =
                    EnvironmentDiff.describe(
                            commit.files(),
                            repository.prefix(),
                            EnvironmentDiff.fromBlobs(
                                    blobs, GitReader.parentOf(commit), commit.hash()));
            entries.add(entry(project, commit, changes));
        }
        if (filter.code()) {
            var known = ai.stream().map(Commit::hash).collect(Collectors.toSet());
            git
                    .log(
                            repository,
                            null,
                            List.of(),
                            false,
                            filter.from(),
                            filter.before(),
                            0,
                            limit)
                    .stream()
                    .filter(commit -> !known.contains(commit.hash()))
                    .forEach(commit -> entries.add(entry(project, commit, List.of())));
        }
        return entries;
    }

    private static Entry entry(Project project, Commit commit, List<AiChange> changes) {
        return new Entry(
                Type.COMMIT,
                project.id(),
                project.name(),
                commit.date(),
                commit.subject(),
                commit.author(),
                commit.hash(),
                null,
                false,
                null,
                changes);
    }

    private List<Entry> localEntries(String projectId, String projectName, Filter filter) {
        return local
                .changes(
                        projectId,
                        projectId == null,
                        filter.from(),
                        filter.before(),
                        filter.limit() + 1)
                .stream()
                .map(change ->
                        new Entry(
                                Type.LOCAL,
                                change.projectId(),
                                projectName,
                                change.at(),
                                null,
                                null,
                                null,
                                null,
                                false,
                                change.id(),
                                change.changes()))
                .toList();
    }

    private List<Entry> operationEntries(List<Project> selected, Filter filter) {
        var names = selected.stream().collect(Collectors.toMap(Project::id, Project::name));
        return operations.find(filter.projectId(), 1_000).stream()
                .filter(operation ->
                        !operation.createdAt().isBefore(filter.from())
                                && operation.createdAt().isBefore(filter.before()))
                .map(operation ->
                        new Entry(
                                Type.OPERATION,
                                operation.projectId(),
                                names.get(operation.projectId()),
                                operation.createdAt(),
                                operation.title(),
                                null,
                                null,
                                operation.id(),
                                operation.undoneAt() != null,
                                null,
                                List.of(
                                        new AiChange(
                                                kindOf(operation),
                                                AiChange.Action.MODIFIED,
                                                operation.title(),
                                                List.of(),
                                                List.of()))))
                .toList();
    }

    private static Kind kindOf(Operation operation) {
        var prefix = operation.type().replaceFirst("\\..*", "").toUpperCase(Locale.ROOT);
        for (var kind : Kind.values()) {
            if (kind.name().equals(prefix)) {
                return kind;
            }
        }
        return Kind.OTHER;
    }

    private static boolean matches(Entry entry, Filter filter) {
        // O Git ignora datas que não entende; aqui o limite vale sempre.
        if (entry.at().isBefore(filter.from()) || !entry.at().isBefore(filter.before())) {
            return false;
        }
        if (entry.changes().isEmpty()) {
            return filter.code();
        }
        return filter.kinds().isEmpty()
                || entry.changes().stream()
                        .anyMatch(change -> filter.kinds().contains(change.kind()));
    }

    /** O que mudou no ambiente de IA entre duas versões. */
    List<AiChange> compare(String projectId, String from, String to) {
        var repository = git.require(projectId);
        var files = git.compare(repository, from, to, EnvironmentDiff.PATHS);
        var blobs =
                git.blobs(repository, EnvironmentDiff.names(files, repository.prefix(), from, to));
        return EnvironmentDiff.describe(
                files, repository.prefix(), EnvironmentDiff.fromBlobs(blobs, from, to));
    }
}
