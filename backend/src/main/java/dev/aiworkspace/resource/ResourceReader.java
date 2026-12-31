package dev.aiworkspace.resource;

import dev.aiworkspace.claude.ClaudeLocations;
import dev.aiworkspace.claude.FrontMatter;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.project.Project;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Hashes;
import dev.aiworkspace.shared.Redactor;
import dev.aiworkspace.shared.TextDocument;
import dev.aiworkspace.workspace.DirectoryEntry;
import dev.aiworkspace.workspace.SafeReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Lê recursos em qualquer escopo permitido. */
@Service
public class ResourceReader {

    static final int MAX_FILE_BYTES = 1024 * 1024;
    private static final int MAX_FILES = 300;
    private static final int MAX_DEPTH = 8;

    private final ProjectService projects;
    private final ClaudeLocations locations;
    private final SafeReader reader;

    ResourceReader(ProjectService projects, ClaudeLocations locations, SafeReader reader) {
        this.projects = projects;
        this.locations = locations;
        this.reader = reader;
    }

    /** {@code readable} é falso para links e arquivos grandes demais. */
    public record Entry(String path, Long size, boolean readable) {}

    /**
     * @param text nulo se não dá para mostrar; o motivo vem em {@code problem}
     * @param hash versão no disco, exigida para gravar por cima
     * @param problem por que não pode ser mostrado ou editado
     */
    public record FileContent(String text, String hash, String problem) {}

    /** Recurso inteiro. {@code complete} é falso se houver link, arquivo grande ou em excesso. */
    public record Contents(List<ResourceFile> files, List<Entry> entries, boolean complete) {}

    record Summary(ResourceRef ref, String name, String description, String fingerprint) {}

    public Path root(Scope scope, String projectId) {
        return switch (scope) {
            case USER -> locations.personal().orElseThrow(ApiException::accessDenied);
            case MANAGED -> locations.managed().orElseThrow(ApiException::accessDenied);
            case PROJECT, LOCAL -> projects.root(projectId);
        };
    }

    boolean exists(ResourceRef ref) {
        SafePaths.requireSafe(List.of(ref.path()));
        return ref.kind() == ResourceKind.SKILL
                ? !reader.list(root(ref.scope(), ref.projectId()), ref.location()).isEmpty()
                : reader.readBytes(
                                root(ref.scope(), ref.projectId()), ref.location(), MAX_FILE_BYTES)
                        != null;
    }

    public Contents read(ResourceRef ref) {
        SafePaths.requireSafe(List.of(ref.path()));
        var root = root(ref.scope(), ref.projectId());
        var entries = new ArrayList<Entry>();
        var complete = true;
        if (ref.kind() == ResourceKind.SKILL) {
            complete = collect(root, ref.location(), "", 0, entries);
        } else {
            var content = reader.readBytes(root, ref.location(), MAX_FILE_BYTES);
            if (content != null) {
                entries.add(new Entry(ref.entry(), (long) content.length, true));
            }
        }
        var files = new ArrayList<ResourceFile>();
        for (var entry : entries) {
            var content =
                    entry.readable()
                            ? reader.readBytes(root, ref.locationOf(entry.path()), MAX_FILE_BYTES)
                            : null;
            if (content == null) {
                complete = false;
            } else {
                files.add(new ResourceFile(entry.path(), content));
            }
        }
        if (files.stream().noneMatch(file -> file.path().equals(ref.entry()))) {
            throw ApiException.notFound("Recurso não encontrado. Ele pode ter sido removido.");
        }
        return new Contents(files, entries, complete);
    }

    FileContent file(ResourceRef ref, String path) {
        SafePaths.requireSafe(List.of(ref.path(), path));
        var content =
                reader.readBytes(
                        root(ref.scope(), ref.projectId()), ref.locationOf(path), MAX_FILE_BYTES);
        if (content == null) {
            return new FileContent(null, null, "O arquivo não pode ser lido ou passa de 1 MB.");
        }
        return content(content);
    }

    static FileContent content(byte[] content) {
        var document = TextDocument.decode(content);
        var unreadable = document.problem() != null && document.text().isEmpty();
        return new FileContent(
                unreadable ? null : document.text(), Hashes.sha256(content), document.problem());
    }

    /** Nomes dos recursos de um projeto, na ordem da pasta. */
    public List<ResourceRef> list(String projectId, ResourceKind kind) {
        var result = new ArrayList<Summary>();
        addAll(result, kind, Scope.PROJECT, projects.get(projectId));
        return result.stream().map(Summary::ref).toList();
    }

    /** Todos os recursos do tipo nos projetos cadastrados e, com permissão, no escopo pessoal. */
    List<Summary> findAll(ResourceKind kind) {
        var result = new ArrayList<Summary>();
        if (locations.personalAllowed()) {
            addAll(result, kind, Scope.USER, null);
        }
        for (var project : projects.all()) {
            addAll(result, kind, Scope.PROJECT, project);
        }
        return result;
    }

    private void addAll(List<Summary> result, ResourceKind kind, Scope scope, Project project) {
        var projectId = project == null ? null : project.id();
        Path root;
        try {
            root = root(scope, projectId);
        } catch (ApiException e) {
            return; // projeto em disco desconectado
        }
        var folder = ResourceRef.folder(kind, scope);
        var paths =
                kind == ResourceKind.SKILL
                        ? reader.list(root, folder).stream()
                                .filter(entry -> entry.type() == DirectoryEntry.Type.DIRECTORY)
                                .map(DirectoryEntry::name)
                                .filter(name -> !name.equalsIgnoreCase("synced"))
                                .toList()
                        : reader.findFiles(root, folder, ".md");
        for (var path : paths) {
            try {
                result.add(summarize(new ResourceRef(kind, scope, projectId, path)));
            } catch (ApiException e) {
                // Pasta sem SKILL.md ou nome que não é aceito: não é um recurso.
            }
        }
    }

    Summary summarize(ResourceRef ref) {
        var files = read(ref).files();
        var header = header(ref, files);
        var name = header.text("name");
        var description = header.text("description");
        return new Summary(
                ref,
                ref.kind() == ResourceKind.AGENT && name != null ? name : ref.displayName(),
                description == null ? null : Redactor.redact(description),
                ResourceFile.fingerprint(files));
    }

    static FrontMatter header(ResourceRef ref, List<ResourceFile> files) {
        return files.stream()
                .filter(file -> file.path().equals(ref.entry()))
                .map(file -> FrontMatter.parse(TextDocument.decode(file.content()).text()))
                .findFirst()
                .orElseThrow();
    }

    /** Devolve falso se parou antes do fim. */
    private boolean collect(
            Path root, String folder, String prefix, int depth, List<Entry> entries) {
        for (var entry : reader.list(root, folder + "/" + prefix)) {
            if (entries.size() == MAX_FILES) {
                return false;
            }
            var path = prefix + entry.name();
            if (entry.type() == DirectoryEntry.Type.DIRECTORY) {
                if (depth == MAX_DEPTH || !collect(root, folder, path + "/", depth + 1, entries)) {
                    return false;
                }
            } else {
                var readable =
                        entry.type() == DirectoryEntry.Type.FILE && entry.size() <= MAX_FILE_BYTES;
                entries.add(new Entry(path, entry.size(), readable));
            }
        }
        return true;
    }
}
