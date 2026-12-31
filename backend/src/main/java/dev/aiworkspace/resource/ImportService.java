package dev.aiworkspace.resource;

import dev.aiworkspace.claude.FrontMatter;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.resource.ImportSource.Candidate;
import dev.aiworkspace.resource.ImportedSkillRepository.ImportedSkill;
import dev.aiworkspace.resource.ResourceReader.Entry;
import dev.aiworkspace.resource.ResourceReader.FileContent;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.workspace.AuthorizedPathResolver;
import dev.aiworkspace.workspace.FolderInstaller;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Importa recursos de fora em três passos: abrir a origem, inspecionar e confirmar.
 *
 * <p>Os arquivos ficam na memória entre os passos, e a gravação é um conjunto de alterações: só
 * entra no destino o que foi inspecionado.
 */
@Service
class ImportService {

    private static final int MAX_SESSIONS = 4;

    private final GitHubClient github;
    private final ResourceReader reader;
    private final ResourceService resources;
    private final AuthorizedPathResolver resolver;
    private final FolderInstaller folders;

    private record Session(ResourceKind kind, ImportSource source, List<ResourceFile> files) {}

    private final Map<String, Session> sessions =
            new LinkedHashMap<>() {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Session> eldest) {
                    return size() > MAX_SESSIONS;
                }
            };

    ImportService(
            GitHubClient github,
            ResourceReader reader,
            ResourceService resources,
            AuthorizedPathResolver resolver,
            FolderInstaller folders) {
        this.github = github;
        this.reader = reader;
        this.resources = resources;
        this.resolver = resolver;
        this.folders = folders;
    }

    /** {@code repository} e {@code commit} são nulos em importação local. */
    record Opened(
            String id,
            ResourceKind kind,
            String repository,
            String commit,
            GitHubClient.Repository details,
            List<Candidate> candidates) {}

    /**
     * @param changeId prévia a confirmar; nula quando não pode ser instalado
     * @param widens amplia permissões; a interface pede uma confirmação própria
     * @param reason por que não pode ser instalado
     */
    record Prepared(
            String name,
            String description,
            List<Entry> files,
            List<ResourceInspector.Finding> findings,
            boolean exists,
            boolean blocked,
            List<String> warnings,
            boolean widens,
            String reason,
            String changeId,
            String fingerprint) {}

    Opened open(ResourceKind kind, String text) {
        requireImportable(kind);
        var url = GitHubUrl.parse(text);
        var source = open(kind, url);
        var candidates = source.candidates();
        if (candidates.isEmpty()) {
            throw ApiException.rejected(
                    "NO_SKILL",
                    kind == ResourceKind.SKILL
                            ? "Nenhum arquivo SKILL.md foi encontrado nesse endereço."
                            : "Nenhum " + kind.label() + " foi encontrado nesse endereço.");
        }
        var id = save(null, new Session(kind, source, null));
        return new Opened(
                id,
                kind,
                url.owner() + "/" + url.repository(),
                source.commit(),
                github.repository(url.owner(), url.repository()),
                candidates);
    }

    /** Pasta ou arquivo que o usuário escolheu no seletor nativo. */
    Opened openLocal(ResourceKind kind, String rawPath) {
        requireImportable(kind);
        ImportSource.Local source;
        if (kind == ResourceKind.SKILL) {
            var folder = resolver.resolveRoot(rawPath);
            source =
                    ImportSource.Local.of(
                            kind,
                            folder.getFileName().toString(),
                            folders.read(folder.getParent(), folder.getFileName().toString()));
        } else {
            var file = resolver.resolveFile(rawPath);
            try {
                var name = file.getFileName().toString();
                source = ImportSource.Local.of(kind, name, Map.of(name, Files.readAllBytes(file)));
            } catch (IOException e) {
                throw ApiException.accessDenied();
            }
        }
        return new Opened(
                save(null, new Session(kind, source, null)),
                kind,
                null,
                null,
                null,
                source.candidates());
    }

    Prepared prepare(String id, String path, Scope scope, String projectId, boolean replace) {
        var session = session(id);
        var candidate =
                session.source().candidates().stream()
                        .filter(item -> item.path().equals(path))
                        .findFirst()
                        .orElseThrow(
                                () -> ApiException.notFound("Recurso não encontrado na origem."));
        var kind = session.kind();
        var files = session.source().files(path);
        var entry = kind == ResourceKind.SKILL ? "SKILL.md" : files.getFirst().path();
        var header =
                FrontMatter.parse(
                        files.stream()
                                .filter(file -> file.path().equals(entry))
                                .findFirst()
                                .orElseThrow()
                                .text());
        var name =
                path.isEmpty() && header.text("name") != null
                        ? header.text("name")
                        : candidate.name();
        if (kind != ResourceKind.SKILL) {
            name = candidate.name();
        }
        SafePaths.requireValidName(name);
        save(id, new Session(kind, session.source(), files));

        var target =
                new ResourceRef(
                        kind, scope, projectId, kind == ResourceKind.SKILL ? name : name + ".md");
        var findings = ResourceInspector.inspect(files, entry);
        var blocked =
                findings.stream()
                        .anyMatch(finding -> finding.level() == ResourceInspector.Level.BLOCKING);
        var exists = reader.exists(target);
        ApiException failure = null;
        dev.aiworkspace.change.ChangeService.Preview preview = null;
        if (!blocked && (!exists || replace)) {
            try {
                preview =
                        resources.planFiles(
                                target,
                                kind == ResourceKind.SKILL
                                        ? files
                                        : List.of(
                                                new ResourceFile(
                                                        target.entry(),
                                                        files.getFirst().content())),
                                replace,
                                kind.type("import"),
                                "Importar " + kind.label() + " " + name,
                                resources.originMeta(
                                        target, origin(session.source(), path, files)));
            } catch (ApiException e) {
                failure = e;
            }
        }
        // A tela já mostra os pontos de atenção em uma lista própria.
        var shown = ResourceService.attention(target, files);
        return new Prepared(
                name,
                header.text("description"),
                files.stream()
                        .map(file -> new Entry(file.path(), (long) file.content().length, true))
                        .toList(),
                findings,
                exists,
                blocked,
                preview == null
                        ? List.of()
                        : preview.warnings().stream()
                                .filter(text -> !shown.contains(text))
                                .toList(),
                preview != null && preview.widens(),
                failure == null ? null : failure.getBody().getDetail(),
                preview == null ? null : preview.id(),
                preview == null ? null : preview.fingerprint());
    }

    FileContent file(String id, String path) {
        var files = session(id).files();
        if (files == null) {
            throw ApiException.conflict(
                    "NOT_INSPECTED", "Inspecione o recurso antes de continuar.");
        }
        return files.stream()
                .filter(file -> file.path().equals(path))
                .findFirst()
                .map(file -> ResourceReader.content(file.content()))
                .orElseThrow(() -> ApiException.notFound("Arquivo não encontrado."));
    }

    // Referência
    // -----------------------------------------------------------------------------------

    /** "feat/x/pasta" pode ser branch "feat" ou "feat/x": tenta do menor para o maior. */
    ImportSource.GitHub open(ResourceKind kind, GitHubUrl url) {
        var rest = url.rest();
        for (var size = rest.isEmpty() ? 0 : 1; size <= Math.min(4, rest.size()); size++) {
            var ref = size == 0 ? null : String.join("/", rest.subList(0, size));
            var commit =
                    github.findCommit(url.owner(), url.repository(), ref == null ? "HEAD" : ref);
            if (commit != null) {
                var folder = String.join("/", rest.subList(size, rest.size()));
                if (kind == ResourceKind.SKILL
                        && ImportSource.lastSegment(folder).equals("SKILL.md")) {
                    folder = folder.replaceFirst("/?SKILL\\.md$", "");
                }
                return new ImportSource.GitHub(
                        github,
                        url,
                        commit,
                        ref,
                        folder,
                        kind,
                        github.tree(url.owner(), url.repository(), commit));
            }
        }
        throw ApiException.notFound(
                "Repositório ou branch não encontrado. Se for privado, conecte a conta do GitHub.");
    }

    /** Só Skills do GitHub têm origem acompanhada, para oferecer atualizações. */
    static ImportedSkill origin(ImportSource source, String path, List<ResourceFile> files) {
        return source instanceof ImportSource.GitHub origin && origin.kind() == ResourceKind.SKILL
                ? new ImportedSkill(
                        null,
                        null,
                        null,
                        origin.sourceUrl(path),
                        origin.commit(),
                        origin.ref(),
                        ResourceFile.fingerprint(files),
                        Instant.now(),
                        null)
                : null;
    }

    private static void requireImportable(ResourceKind kind) {
        if (kind == ResourceKind.COMMAND) {
            throw ApiException.rejected("READ_ONLY", "Comandos são o formato antigo.");
        }
    }

    // Sessões
    // --------------------------------------------------------------------------------------

    private String save(String id, Session session) {
        var key = id == null ? UUID.randomUUID().toString() : id;
        synchronized (sessions) {
            sessions.put(key, session);
        }
        return key;
    }

    private Session session(String id) {
        synchronized (sessions) {
            var session = sessions.get(id);
            if (session == null) {
                throw ApiException.notFound("Esta importação expirou. Abra a origem de novo.");
            }
            return session;
        }
    }
}
