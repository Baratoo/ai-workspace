package dev.aiworkspace.skill;

import dev.aiworkspace.claude.ClaudeLocations;
import dev.aiworkspace.claude.InventoryItem;
import dev.aiworkspace.claude.InventoryItem.Kind;
import dev.aiworkspace.claude.InventoryService;
import dev.aiworkspace.claude.InventoryService.Problem;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.workspace.DirectoryEntry;
import dev.aiworkspace.workspace.SafeReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Skills e comandos que o projeto enxerga, em qualquer escopo. Somente leitura. */
@Service
class InstalledSkillService {

    static final int MAX_FILE_BYTES = 1024 * 1024;
    private static final int MAX_FILES = 300;
    private static final int MAX_DEPTH = 8;

    private final InventoryService inventory;
    private final ProjectService projects;
    private final ClaudeLocations locations;
    private final SafeReader reader;
    private final ImportedSkillService imported;

    InstalledSkillService(
            InventoryService inventory,
            ProjectService projects,
            ClaudeLocations locations,
            SafeReader reader,
            ImportedSkillService imported) {
        this.inventory = inventory;
        this.projects = projects;
        this.locations = locations;
        this.reader = reader;
        this.imported = imported;
    }

    record SkillList(boolean personalIncluded, List<InventoryItem> items, List<Problem> problems) {}

    /** Item da pasta; {@code readable} é falso para links e arquivos grandes demais. */
    record Entry(String path, Long size, boolean readable) {}

    record Details(
            List<Entry> files,
            boolean truncated,
            List<SkillInspector.Finding> findings,
            ImportedSkillService.Origin origin) {}

    record FileContent(String text, String problem) {}

    /** Pasta (Skill) ou arquivo (comando) dentro de uma raiz permitida. */
    private record Location(Path root, String relative, Kind kind) {}

    SkillList list(String projectId) {
        var all = inventory.read(projectId);
        return new SkillList(
                all.personalIncluded(),
                all.items().stream()
                        .filter(item -> item.kind() == Kind.SKILL || item.kind() == Kind.COMMAND)
                        .toList(),
                all.problems().stream()
                        .filter(problem ->
                                problem.file().contains("skills/")
                                        || problem.file().contains("commands/"))
                        .toList());
    }

    Details details(String projectId, Kind kind, Scope scope, String name) {
        var location = locate(projectId, kind, scope, name);
        if (kind == Kind.COMMAND) {
            var content = reader.readBytes(location.root(), location.relative(), MAX_FILE_BYTES);
            var bytes = content == null ? new byte[0] : content;
            return new Details(
                    List.of(new Entry("SKILL.md", (long) bytes.length, content != null)),
                    false,
                    SkillInspector.inspect(List.of(new SkillFile("SKILL.md", bytes))).stream()
                            .filter(finding -> !finding.code().equals("NO_LICENSE"))
                            .toList(),
                    null);
        }
        var entries = new ArrayList<Entry>();
        var complete = collect(location.root(), location.relative(), "", 0, entries);
        var files = new ArrayList<SkillFile>();
        for (var entry : entries) {
            var content = entry.readable() ? read(location, entry.path()) : null;
            if (content != null) {
                files.add(new SkillFile(entry.path(), content));
            }
        }
        return new Details(
                entries,
                !complete,
                SkillInspector.inspect(files),
                scope == Scope.PROJECT ? imported.origin(projectId, name) : null);
    }

    FileContent file(String projectId, Kind kind, Scope scope, String name, String path) {
        var location = locate(projectId, kind, scope, name);
        var content =
                kind == Kind.COMMAND
                        ? reader.readBytes(location.root(), location.relative(), MAX_FILE_BYTES)
                        : read(location, path);
        if (content == null) {
            return new FileContent(null, "O arquivo não pode ser lido ou passa de 1 MB.");
        }
        var file = new SkillFile(path, content);
        return file.isText()
                ? new FileContent(file.text(), null)
                : new FileContent(null, "Este arquivo é binário.");
    }

    private byte[] read(Location skill, String path) {
        return reader.readBytes(skill.root(), skill.relative() + "/" + path, MAX_FILE_BYTES);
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

    /** O nome só é aceito se estiver na lista que o próprio backend montou. */
    private Location locate(String projectId, Kind kind, Scope scope, String name) {
        var known =
                (kind == Kind.SKILL || kind == Kind.COMMAND)
                        && inventory.read(projectId).items().stream()
                                .anyMatch(item ->
                                        item.kind() == kind
                                                && item.scope() == scope
                                                && item.name().equals(name));
        if (!known) {
            throw ApiException.notFound("Skill não encontrada. Ela pode ter sido removida.");
        }
        var root =
                switch (scope) {
                    case USER -> locations.personal().orElseThrow(ApiException::accessDenied);
                    case MANAGED -> locations.managed().orElseThrow(ApiException::accessDenied);
                    case PROJECT, LOCAL -> projects.root(projectId);
                };
        var base = scope == Scope.USER ? "" : ".claude/";
        return new Location(
                root,
                kind == Kind.SKILL
                        ? base + "skills/" + name
                        : base + "commands/" + name.replace(':', '/') + ".md",
                kind);
    }
}
