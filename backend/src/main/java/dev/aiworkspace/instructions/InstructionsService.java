package dev.aiworkspace.instructions;

import dev.aiworkspace.claude.ClaudeLocations;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Hashes;
import dev.aiworkspace.shared.TextDocument;
import dev.aiworkspace.workspace.AuthorizedPathResolver;
import dev.aiworkspace.workspace.FileBackups;
import dev.aiworkspace.workspace.SafeWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Lê e grava os arquivos CLAUDE.md de um projeto. Os de outros escopos são só leitura. */
@Service
class InstructionsService {

    /** Bem acima do limite de edição, só para não carregar um arquivo absurdo na memória. */
    private static final int MAX_READ = 8 * 1024 * 1024;

    private final ProjectService projects;
    private final ClaudeLocations locations;
    private final AuthorizedPathResolver resolver;
    private final SafeWriter writer;
    private final FileBackups backups;

    InstructionsService(
            ProjectService projects,
            ClaudeLocations locations,
            AuthorizedPathResolver resolver,
            SafeWriter writer,
            FileBackups backups) {
        this.projects = projects;
        this.locations = locations;
        this.resolver = resolver;
        this.writer = writer;
        this.backups = backups;
    }

    record Summary(String key, String path, boolean exists) {}

    /**
     * @param hash versão no disco; nulo se o arquivo não existe
     * @param reason por que não pode ser editado, ou nulo
     */
    record Document(
            String key,
            String path,
            boolean exists,
            boolean editable,
            String reason,
            String text,
            String hash) {}

    private record Location(
            String key, Path root, String relative, String label, boolean writable) {

        Path file() {
            return root.resolve(relative);
        }
    }

    List<Summary> list(String projectId) {
        return locations(projectId).stream()
                .map(location ->
                        new Summary(
                                location.key(),
                                location.label(),
                                Files.isRegularFile(location.file())))
                .toList();
    }

    Document open(String projectId, String key) {
        return open(location(projectId, key));
    }

    synchronized Document save(String projectId, String key, String text, String baseHash) {
        var location = location(projectId, key);
        var current = requireEditable(location, baseHash);
        var format = current == null ? TextDocument.empty() : TextDocument.decode(current);
        return write(location, format.encode(text), baseHash);
    }

    List<FileBackups.Backup> backups(String projectId, String key) {
        return backups.list(location(projectId, key).file());
    }

    String backup(String projectId, String key, String backupId) {
        return TextDocument.decode(backups.read(location(projectId, key).file(), backupId)).text();
    }

    synchronized Document restore(String projectId, String key, String backupId, String baseHash) {
        var location = location(projectId, key);
        var content = backups.read(location.file(), backupId);
        requireEditable(location, baseHash);
        return write(location, content, baseHash);
    }

    private Document write(Location location, byte[] content, String baseHash) {
        if (content.length > TextDocument.MAX_BYTES) {
            throw ApiException.rejected("TOO_LARGE", "O texto passa do limite de 512 KB.");
        }
        writer.write(
                location.root(),
                location.relative(),
                content,
                baseHash,
                current -> backups.save(location.file(), current));
        return open(location);
    }

    private byte[] requireEditable(Location location, String baseHash) {
        var current = read(location);
        var hash = current == null ? null : Hashes.sha256(current);
        if (hash == null ? baseHash != null : !hash.equals(baseHash)) {
            throw SafeWriter.changedOutside();
        }
        var reason = readOnlyReason(location, current);
        if (reason != null) {
            throw ApiException.rejected("READ_ONLY", reason);
        }
        return current;
    }

    private Document open(Location location) {
        byte[] content;
        try {
            content = read(location);
        } catch (ApiException e) {
            return new Document(
                    location.key(),
                    location.label(),
                    true,
                    false,
                    "O arquivo é um link para fora do projeto ou não pode ser lido.",
                    "",
                    null);
        }
        var reason = readOnlyReason(location, content);
        return new Document(
                location.key(),
                location.label(),
                content != null,
                reason == null,
                reason,
                content == null ? "" : TextDocument.decode(content).text(),
                content == null ? null : Hashes.sha256(content));
    }

    private static String readOnlyReason(Location location, byte[] content) {
        if (!location.writable()) {
            return "Este arquivo vale para outros projetos e aqui é somente leitura.";
        }
        if (content == null) {
            return null;
        }
        var problem = TextDocument.decode(content).problem();
        if (problem != null) {
            return problem;
        }
        if (Files.isSymbolicLink(location.file())) {
            return "O arquivo é um link.";
        }
        return Files.isWritable(location.file())
                ? null
                : "O arquivo está protegido contra gravação.";
    }

    /** Nulo quando o arquivo não existe. */
    private byte[] read(Location location) {
        try {
            var file = resolver.resolveInside(location.root(), location.relative());
            if (!Files.isRegularFile(file)) {
                throw ApiException.accessDenied();
            }
            try (var stream = Files.newInputStream(file)) {
                var content = stream.readNBytes(MAX_READ + 1);
                if (content.length > MAX_READ) {
                    throw ApiException.accessDenied();
                }
                return content;
            }
        } catch (ApiException e) {
            if (e.code().equals("NOT_FOUND")) {
                return null;
            }
            throw e;
        } catch (IOException e) {
            throw ApiException.accessDenied();
        }
    }

    private Location location(String projectId, String key) {
        return locations(projectId).stream()
                .filter(location -> location.key().equals(key))
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("Arquivo não encontrado."));
    }

    private List<Location> locations(String projectId) {
        var root = projects.root(projectId);
        var result = new ArrayList<Location>();
        result.add(new Location("project", root, "CLAUDE.md", "CLAUDE.md", true));
        result.add(new Location("folder", root, ".claude/CLAUDE.md", ".claude/CLAUDE.md", true));
        result.add(new Location("local", root, "CLAUDE.local.md", "CLAUDE.local.md", true));
        locations.personal().ifPresent(home -> addExisting(result, "personal", home));
        locations.managed().ifPresent(home -> addExisting(result, "managed", home));
        return result;
    }

    private static void addExisting(List<Location> result, String key, Path root) {
        var file = root.resolve("CLAUDE.md");
        if (Files.isRegularFile(file)) {
            result.add(new Location(key, root, "CLAUDE.md", file.toString(), false));
        }
    }
}
