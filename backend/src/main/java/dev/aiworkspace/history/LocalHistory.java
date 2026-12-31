package dev.aiworkspace.history;

import dev.aiworkspace.change.ChangeService;
import dev.aiworkspace.change.ObjectStore;
import dev.aiworkspace.change.OperationRepository;
import dev.aiworkspace.claude.ClaudeLocations;
import dev.aiworkspace.git.GitReader;
import dev.aiworkspace.git.GitReader.Change;
import dev.aiworkspace.git.GitReader.ChangedFile;
import dev.aiworkspace.git.GitService.FileVersions;
import dev.aiworkspace.history.ObservationRepository.Observation;
import dev.aiworkspace.history.ObservationRepository.Source;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.TextDocument;
import dev.aiworkspace.workspace.SafeReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Histórico do que o Git não acompanha: CLAUDE.local.md, settings.local.json, a configuração
 * pessoal e projetos sem repositório.
 *
 * <p>O aplicativo não vigia o disco. Ele compara quando a linha do tempo é aberta, então a data é a
 * de quando percebeu, e duas mudanças entre aberturas aparecem como uma.
 */
@Service
class LocalHistory {

    private static final int MAX_FILE = 1024 * 1024;
    private static final int MAX_STORED = 256 * 1024;

    private static final List<String> PERSONAL =
            List.of("CLAUDE.md", "settings.json", "skills", "agents", "rules", "commands");

    private final ProjectService projects;
    private final ClaudeLocations locations;
    private final SafeReader reader;
    private final GitReader git;
    private final ObservationRepository repository;
    private final OperationRepository operations;
    private final ObjectStore objects;

    LocalHistory(
            ProjectService projects,
            ClaudeLocations locations,
            SafeReader reader,
            GitReader git,
            ObservationRepository repository,
            OperationRepository operations,
            ObjectStore objects) {
        this.projects = projects;
        this.locations = locations;
        this.reader = reader;
        this.git = git;
        this.repository = repository;
        this.operations = operations;
        this.objects = objects;
    }

    /** Projeto nulo observa a configuração pessoal, se o usuário permitiu a leitura. */
    synchronized void observe(String projectId) {
        if (projectId == null) {
            locations.personal().ifPresent(root -> observe(null, root, PERSONAL, Set.of()));
            return;
        }
        var root = projects.root(projectId);
        observe(projectId, root, EnvironmentDiff.PATHS, tracked(projectId));
    }

    private Set<String> tracked(String projectId) {
        try {
            var found = git.find(projectId);
            return found == null
                    ? Set.of()
                    : git.tracked(found, EnvironmentDiff.PATHS).stream()
                            .filter(path -> path.startsWith(found.prefix()))
                            .map(path -> path.substring(found.prefix().length()))
                            .collect(Collectors.toSet());
        } catch (ApiException e) {
            return Set.of(); // sem Git, tudo é acompanhado aqui
        }
    }

    private void observe(String projectId, Path root, List<String> paths, Set<String> tracked) {
        var latest =
                repository.latest(root).stream()
                        .collect(Collectors.toMap(Observation::path, item -> item));
        var firstTime = latest.isEmpty();
        var present = new TreeSet<String>();
        for (var path : paths) {
            if (path.endsWith(".md") || path.endsWith(".json")) {
                present.add(path);
            } else {
                reader.findFiles(root, path, "").stream()
                        .filter(file -> !path.equals("skills") || !file.startsWith("synced/"))
                        .forEach(file -> present.add(path + "/" + file));
            }
        }
        present.removeAll(tracked);
        var contents = new TreeMap<String, byte[]>();
        for (var path : present) {
            var content = reader.readBytes(root, path, MAX_FILE);
            if (content != null) {
                contents.put(path, content);
            }
        }
        var now = Instant.now();
        for (var file : contents.entrySet()) {
            var path = file.getKey();
            var content = file.getValue();
            var name = objects.nameOf(content);
            var known = latest.get(path);
            if (known != null && name.equals(known.fingerprint())) {
                continue;
            }
            repository.insert(
                    new Observation(
                            0,
                            projectId,
                            root,
                            path,
                            name,
                            store(path, content),
                            content.length,
                            known == null && firstTime ? Source.BASELINE : source(root, path, name),
                            now));
        }
        for (var known : latest.values()) {
            // Sumiu do disco. Se passou a ser versionado, o Git cuida dele daqui em diante.
            if (known.fingerprint() != null
                    && !contents.containsKey(known.path())
                    && !tracked.contains(known.path())) {
                repository.insert(
                        new Observation(
                                0,
                                projectId,
                                root,
                                known.path(),
                                null,
                                null,
                                0,
                                source(root, known.path(), null),
                                now));
            }
        }
        if (firstTime && contents.isEmpty()) {
            // Marca a raiz como já vista, para que o primeiro arquivo criado apareça como novidade.
            repository.insert(
                    new Observation(0, projectId, root, "", null, null, 0, Source.BASELINE, now));
        }
    }

    private Source source(Path root, String path, String name) {
        return operations
                        .lastWritten(root.toString(), path)
                        .filter(written -> Objects.equals(written.name(), name))
                        .isPresent()
                ? Source.APP
                : Source.OUTSIDE;
    }

    /** Texto com segredos ocultos, ou nulo se for binário ou grande. */
    private String store(String path, byte[] content) {
        if (content.length > MAX_STORED) {
            return null;
        }
        var document = TextDocument.decode(content);
        if (document.text().isEmpty() && document.problem() != null) {
            return null;
        }
        var text =
                path.endsWith(".json") ? ChangeService.maskJson(document.text()) : document.text();
        return objects.put(text.getBytes(StandardCharsets.UTF_8));
    }

    /** Mudança percebida, com a descrição pelo significado. */
    record LocalChange(long id, String projectId, Instant at, List<AiChange> changes) {}

    List<LocalChange> changes(
            String projectId, boolean personal, Instant from, Instant before, int limit) {
        var result = new ArrayList<LocalChange>();
        if (personal && !locations.personalAllowed()) {
            return result; // o que já foi registrado some junto com a permissão
        }
        for (var item : repository.outside(projectId, personal, from, before, limit)) {
            var previous = repository.previous(item).filter(old -> old.fingerprint() != null);
            var change =
                    item.fingerprint() == null
                            ? Change.DELETED
                            : previous.isEmpty() ? Change.ADDED : Change.MODIFIED;
            result.add(
                    new LocalChange(
                            item.sequence(),
                            item.projectId(),
                            item.observedAt(),
                            EnvironmentDiff.describe(
                                    List.of(new ChangedFile(change, item.path(), null)),
                                    "",
                                    EnvironmentDiff.contents(
                                            file -> previous.map(this::content).orElse(null),
                                            file -> content(item)))));
        }
        return result;
    }

    FileVersions versions(long id) {
        var item =
                repository
                        .find(id)
                        // O que foi registrado some junto com a permissão.
                        .filter(found -> found.projectId() != null || locations.personalAllowed())
                        .orElseThrow(() -> ApiException.notFound("Registro não encontrado."));
        var before = repository.previous(item).map(this::content).orElse(null);
        var after = content(item);
        return new FileVersions(text(before), text(after), before != null || after != null);
    }

    private byte[] content(Observation item) {
        return item.object() == null ? null : objects.get(item.object());
    }

    private static String text(byte[] content) {
        return content == null ? null : new String(content, StandardCharsets.UTF_8);
    }
}
