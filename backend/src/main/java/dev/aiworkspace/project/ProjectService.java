package dev.aiworkspace.project;

import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.workspace.AuthorizedDirectory;
import dev.aiworkspace.workspace.AuthorizedDirectoryService;
import dev.aiworkspace.workspace.AuthorizedPathResolver;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProjectService {

    private final ProjectRepository repository;
    private final AuthorizedDirectoryService directories;
    private final AuthorizedPathResolver resolver;
    private final ProjectDiscovery discovery;

    ProjectService(
            ProjectRepository repository,
            AuthorizedDirectoryService directories,
            AuthorizedPathResolver resolver,
            ProjectDiscovery discovery) {
        this.repository = repository;
        this.directories = directories;
        this.resolver = resolver;
        this.discovery = discovery;
    }

    List<ProjectSummary> findAll() {
        return repository.findAll().stream().map(this::summarize).toList();
    }

    public Project get(String id) {
        return repository
                .findById(id)
                .orElseThrow(() -> ApiException.notFound("Projeto não encontrado."));
    }

    /** Pasta real do projeto, conferida contra a autorização a cada uso. */
    public Path root(String id) {
        return root(get(id));
    }

    public List<Project> all() {
        return repository.findAll();
    }

    /** Pastas dos projetos cadastrados que existem agora. */
    public Set<Path> roots() {
        return repository.findAll().stream()
                .flatMap(project -> {
                    try {
                        return Stream.of(root(project));
                    } catch (ApiException e) {
                        return Stream.empty();
                    }
                })
                .collect(Collectors.toSet());
    }

    /** Pasta autorizada que contém o projeto; nada acima dela pode ser lido. */
    public Path authorizedRoot(String id) {
        return directories.get(get(id).directoryId()).root();
    }

    private Path root(Project project) {
        var directory = directories.get(project.directoryId()).root();
        var path = Path.of(project.path());
        if (!path.startsWith(directory)) {
            throw ApiException.accessDenied();
        }
        var real = resolver.resolveInside(directory, directory.relativize(path).toString());
        if (!real.equals(path)) { // trocada por um link depois do cadastro
            throw ApiException.accessDenied();
        }
        return real;
    }

    /** Projeto individual, escolhido no seletor nativo. */
    @Transactional
    ProjectSummary addIndividual(String rawPath) {
        var path = resolver.resolveRoot(rawPath);
        return summarize(save(directories.authorizeProject(path), path));
    }

    /** Projetos confirmados pelo usuário dentro de um diretório já autorizado. */
    @Transactional
    List<ProjectSummary> addFrom(String directoryId, List<String> relativePaths) {
        var directory = directories.get(directoryId);
        return relativePaths.stream()
                .map(relative -> resolver.resolveInside(directory.root(), relative))
                .map(path -> {
                    if (!Files.isDirectory(path)) {
                        throw ApiException.invalidDirectory("Escolha uma pasta existente.");
                    }
                    return summarize(save(directory, path));
                })
                .toList();
    }

    Candidates discover(String directoryId) {
        var root = resolver.resolveInside(directories.get(directoryId).root(), "");
        var known =
                repository.findAll().stream()
                        .map(project -> project.path().toLowerCase(Locale.ROOT))
                        .collect(Collectors.toSet());
        var result = discovery.find(root);
        var candidates =
                result.found().stream()
                        .map(item ->
                                new Candidate(
                                        root.relativize(item.path()).toString(),
                                        item.path().getFileName().toString(),
                                        item.markers(),
                                        known.contains(
                                                item.path().toString().toLowerCase(Locale.ROOT))))
                        .toList();
        return new Candidates(candidates, result.partial());
    }

    /** Tira do aplicativo. A autorização criada só para este projeto sai junto. */
    @Transactional
    void remove(String id) {
        var project = get(id);
        repository.deleteById(id);
        var directory = directories.get(project.directoryId());
        if (directory.kind() == AuthorizedDirectory.Kind.PROJECT
                && repository.countByDirectory(directory.id()) == 0) {
            directories.revoke(directory.id());
        }
    }

    private Project save(AuthorizedDirectory directory, Path path) {
        return repository.save(
                new Project(
                        UUID.randomUUID().toString(),
                        directory.id(),
                        path.toString(),
                        Instant.now()));
    }

    private ProjectSummary summarize(Project project) {
        var available = true;
        var markers = ProjectMarkers.NONE;
        try {
            markers = ProjectMarkers.read(root(project));
        } catch (ApiException e) {
            available = false;
        }
        return new ProjectSummary(
                project.id(),
                project.directoryId(),
                project.name(),
                project.path(),
                available,
                markers);
    }

    record ProjectSummary(
            String id,
            String directoryId,
            String name,
            String path,
            boolean available,
            ProjectMarkers markers) {}

    /** {@code path} é relativo ao diretório; vazio significa o próprio diretório. */
    record Candidate(String path, String name, ProjectMarkers markers, boolean added) {}

    record Candidates(List<Candidate> candidates, boolean partial) {}
}
