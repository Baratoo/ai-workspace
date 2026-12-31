package dev.aiworkspace.config;

import dev.aiworkspace.change.FileChange;
import dev.aiworkspace.change.WritableRoots;
import dev.aiworkspace.claude.ClaudeLocations;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Hashes;
import dev.aiworkspace.shared.JsonText;
import dev.aiworkspace.shared.TextDocument;
import dev.aiworkspace.workspace.SafeReader;
import dev.aiworkspace.workspace.SafeWriter;
import java.nio.file.Path;
import org.springframework.stereotype.Component;

/** Abre arquivos JSON do Claude Code e devolve a mudança que os altera sem reescrever o resto. */
@Component
public class ConfigFiles {

    private static final String MCP = ".mcp.json";

    private final ProjectService projects;
    private final ClaudeLocations locations;
    private final WritableRoots roots;
    private final SafeReader reader;

    ConfigFiles(
            ProjectService projects,
            ClaudeLocations locations,
            WritableRoots roots,
            SafeReader reader) {
        this.projects = projects;
        this.locations = locations;
        this.roots = roots;
        this.reader = reader;
    }

    /**
     * @param content nulo se o arquivo não existe
     * @param problem por que não pode ser editado, ou nulo
     */
    public record ConfigFile(
            Path root,
            String path,
            byte[] content,
            TextDocument document,
            JsonText json,
            String problem) {

        boolean exists() {
            return content != null;
        }

        String hash() {
            return content == null ? null : Hashes.sha256(content);
        }

        /** Conteúdo utilizável, ou o erro que explica por que não é. */
        JsonText require() {
            if (problem != null) {
                throw ApiException.rejected("READ_ONLY", problem);
            }
            return json;
        }
    }

    public ConfigFile settings(ConfigTarget target) {
        return open(root(target), target.settingsPath());
    }

    public ConfigFile mcp(String projectId) {
        return open(projects.root(projectId), MCP);
    }

    /** A pasta do escopo, para leitura; nula sem permissão ou se não existe. */
    private Path root(ConfigTarget target) {
        return switch (target.scope()) {
            case PROJECT, LOCAL -> projects.root(target.projectId());
            case USER -> locations.personal().orElseThrow(ApiException::accessDenied);
            case MANAGED -> locations.managed().orElseThrow(ApiException::accessDenied);
        };
    }

    private ConfigFile open(Path root, String path) {
        var content = reader.readBytes(root, path, TextDocument.MAX_BYTES);
        if (content == null) {
            var known = reader.read(root, path, TextDocument.MAX_BYTES);
            return known.missing()
                    ? new ConfigFile(
                            root, path, null, TextDocument.empty(), JsonText.parse(""), null)
                    : new ConfigFile(root, path, null, null, null, known.problem());
        }
        var document = TextDocument.decode(content);
        if (document.problem() != null) {
            return new ConfigFile(root, path, content, document, null, document.problem());
        }
        try {
            return new ConfigFile(
                    root, path, content, document, JsonText.parse(document.text()), null);
        } catch (ApiException e) {
            return new ConfigFile(root, path, content, document, null, e.getBody().getDetail());
        }
    }

    /** Confere permissão e versão antes de montar a mudança. */
    FileChange change(ConfigTarget target, ConfigFile file, JsonText after) {
        roots.of(target.scope(), target.projectId());
        return new FileChange(
                file.root(), file.path(), file.content(), file.document().encode(after.text()));
    }

    /** A versão que o usuário viu na tela ainda é a do disco. */
    static void requireSame(ConfigFile file, String baseHash) {
        if (file.hash() == null ? baseHash != null : !file.hash().equals(baseHash)) {
            throw SafeWriter.changedOutside();
        }
    }
}
