package dev.aiworkspace.claude;

import dev.aiworkspace.claude.InventoryItem.Kind;
import dev.aiworkspace.claude.InventoryItem.Status;
import dev.aiworkspace.claude.SettingsReader.SettingsFile;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.Redactor;
import dev.aiworkspace.workspace.DirectoryEntry;
import dev.aiworkspace.workspace.SafeReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reúne o que o Claude Code encontraria ao abrir o projeto e o que vale em cada caso. */
@Service
public class InventoryService {

    static final int MAX_BYTES = 1024 * 1024;

    private final ProjectService projects;
    private final ClaudeLocations locations;
    private final SafeReader reader;
    private final SettingsReader settingsReader;
    private final McpReader mcpReader;
    private final JsonMapper json;

    InventoryService(
            ProjectService projects,
            ClaudeLocations locations,
            SafeReader reader,
            SettingsReader settingsReader,
            McpReader mcpReader,
            JsonMapper json) {
        this.projects = projects;
        this.locations = locations;
        this.reader = reader;
        this.settingsReader = settingsReader;
        this.mcpReader = mcpReader;
        this.json = json;
    }

    public record Inventory(
            boolean personalIncluded, List<InventoryItem> items, List<Problem> problems) {}

    /** Arquivo que existe mas não pôde ser usado. */
    public record Problem(String file, String message) {}

    /** Uma pasta de configuração: {@code base} é onde ficam skills, agents, rules e commands. */
    private record Source(Scope scope, Path root, String base, String label) {

        String file(String relative) {
            return label + relative;
        }
    }

    public Inventory read(String projectId) {
        return new Reading(projects.root(projectId), projects.authorizedRoot(projectId)).run();
    }

    /** Uma leitura completa; guarda os problemas encontrados no caminho. */
    private final class Reading {

        private final Path project;
        private final Path authorizedRoot;
        private final Source projectSource;
        private final List<Source> sources = new ArrayList<>();
        private final List<Problem> problems = new ArrayList<>();

        Reading(Path project, Path authorizedRoot) {
            this.project = project;
            this.authorizedRoot = authorizedRoot;
            this.projectSource = new Source(Scope.PROJECT, project, ".claude/", ".claude/");
            locations
                    .managed()
                    .ifPresent(root ->
                            sources.add(
                                    new Source(
                                            Scope.MANAGED, root, ".claude/", root + "/.claude/")));
            sources.add(projectSource);
            locations
                    .personal()
                    .ifPresent(root -> sources.add(new Source(Scope.USER, root, "", "~/.claude/")));
        }

        Inventory run() {
            var settings = settingsFiles();
            var items = new ArrayList<InventoryItem>();
            items.addAll(instructions());
            items.addAll(Precedence.combined(rules()));
            items.addAll(settingsReader.settings(settings));
            items.addAll(settingsReader.hooks(settings));
            items.addAll(skillsAndCommands());
            items.addAll(agents());
            items.addAll(mcp());
            return new Inventory(locations.personalAllowed(), items, problems);
        }

        // Instruções -------------------------------------------------------------------------

        private List<InventoryItem> instructions() {
            var claude = new ArrayList<InventoryItem>();
            var agents = new ArrayList<InventoryItem>();
            locations
                    .managed()
                    .ifPresent(root ->
                            addText(claude, Scope.MANAGED, root, "CLAUDE.md", root + "/CLAUDE.md"));
            locations
                    .personal()
                    .ifPresent(root ->
                            addText(claude, Scope.USER, root, "CLAUDE.md", "~/.claude/CLAUDE.md"));
            var shared = claude.size(); // estes não impedem a leitura de AGENTS.md
            for (var folder : foldersDownToProject()) {
                var label = folder.equals(project) ? "" : folder + "/";
                addText(claude, Scope.PROJECT, folder, "CLAUDE.md", label + "CLAUDE.md");
                addText(
                        claude,
                        Scope.PROJECT,
                        folder,
                        ".claude/CLAUDE.md",
                        label + ".claude/CLAUDE.md");
                addText(claude, Scope.LOCAL, folder, "CLAUDE.local.md", label + "CLAUDE.local.md");
                addText(agents, Scope.PROJECT, folder, "AGENTS.md", label + "AGENTS.md");
                addText(
                        agents,
                        Scope.PROJECT,
                        folder,
                        ".claude/AGENTS.md",
                        label + ".claude/AGENTS.md");
            }
            if (claude.size() == shared) {
                claude.addAll(agents);
                return Precedence.combined(claude);
            }
            var result = new ArrayList<>(Precedence.combined(claude));
            agents.forEach(item ->
                    result.add(
                            item.with(
                                    Status.IGNORED,
                                    "Por padrão, só é lido quando não há CLAUDE.md no"
                                            + " projeto.")));
            return result;
        }

        /** Da pasta autorizada até o projeto: acima dela o aplicativo não pode ler. */
        private List<Path> foldersDownToProject() {
            var folders = new ArrayList<Path>();
            for (var folder = project;
                    folder != null && folder.startsWith(authorizedRoot);
                    folder = folder.getParent()) {
                folders.addFirst(folder);
            }
            return folders;
        }

        private void addText(
                List<InventoryItem> items, Scope scope, Path root, String path, String label) {
            var text = text(root, path, label);
            if (text != null) {
                var lines = text.lines().count();
                items.add(
                        item(
                                Kind.INSTRUCTIONS,
                                label,
                                scope,
                                label,
                                List.of(lines == 1 ? "1 linha" : lines + " linhas"),
                                null));
            }
        }

        private List<InventoryItem> rules() {
            var items = new ArrayList<InventoryItem>();
            for (var source : sources) {
                for (var path : reader.findFiles(source.root(), source.base() + "rules", ".md")) {
                    var file = source.file("rules/" + path);
                    var text = text(source.root(), source.base() + "rules/" + path, file);
                    if (text == null) {
                        continue;
                    }
                    var matter = frontMatter(text, file);
                    var paths = matter.list("paths", ",");
                    items.add(
                            item(
                                    Kind.RULE,
                                    path,
                                    source.scope(),
                                    file,
                                    paths.isEmpty()
                                            ? List.of("sempre carregada")
                                            : List.of(
                                                    "só para arquivos: "
                                                            + String.join(", ", paths)),
                                    null));
                }
            }
            return items;
        }

        // Settings ---------------------------------------------------------------------------

        private List<SettingsFile> settingsFiles() {
            var files = new ArrayList<SettingsFile>();
            locations
                    .managed()
                    .ifPresent(root -> {
                        addSettings(
                                files,
                                Scope.MANAGED,
                                root,
                                "managed-settings.json",
                                root + "/managed-settings.json");
                        for (var entry : reader.list(root, "managed-settings.d")) {
                            if (entry.name().endsWith(".json")) {
                                var path = "managed-settings.d/" + entry.name();
                                addSettings(files, Scope.MANAGED, root, path, root + "/" + path);
                            }
                        }
                    });
            addSettings(
                    files,
                    Scope.LOCAL,
                    project,
                    ".claude/settings.local.json",
                    ".claude/settings.local.json");
            addSettings(
                    files,
                    Scope.PROJECT,
                    project,
                    ".claude/settings.json",
                    ".claude/settings.json");
            locations
                    .personal()
                    .ifPresent(root ->
                            addSettings(
                                    files,
                                    Scope.USER,
                                    root,
                                    "settings.json",
                                    "~/.claude/settings.json"));
            return files;
        }

        private void addSettings(
                List<SettingsFile> files, Scope scope, Path root, String path, String label) {
            var content = json(root, path, label);
            if (content != null) {
                files.add(new SettingsFile(scope, label, content));
            }
        }

        // Skills, comandos e subagents ---------------------------------------------------------

        private List<InventoryItem> skillsAndCommands() {
            var skills = new ArrayList<InventoryItem>();
            var commands = new ArrayList<InventoryItem>();
            for (var source : sources) {
                skills.addAll(skills(source));
                for (var path :
                        reader.findFiles(source.root(), source.base() + "commands", ".md")) {
                    var file = source.file("commands/" + path);
                    var text = text(source.root(), source.base() + "commands/" + path, file);
                    if (text != null) {
                        var name = path.substring(0, path.length() - 3).replace('/', ':');
                        commands.add(
                                described(
                                        Kind.COMMAND, name, source, file, frontMatter(text, file)));
                    }
                }
            }
            var result = new ArrayList<>(Precedence.winnerPerName(skills, Precedence.SKILLS));
            var skillNames = new HashSet<String>();
            skills.forEach(skill -> skillNames.add(skill.name().toLowerCase(Locale.ROOT)));
            for (var command : Precedence.winnerPerName(commands, Precedence.SKILLS)) {
                result.add(
                        skillNames.contains(command.name().toLowerCase(Locale.ROOT))
                                ? command.with(
                                        Status.OVERRIDDEN, "Substituído pela Skill de mesmo nome.")
                                : command);
            }
            return result;
        }

        private List<InventoryItem> skills(Source source) {
            var items = new ArrayList<InventoryItem>();
            for (var entry : reader.list(source.root(), source.base() + "skills")) {
                if (entry.type() == DirectoryEntry.Type.FILE
                        || entry.name().equalsIgnoreCase("synced")) {
                    continue; // "synced" é reservado às Skills do claude.ai
                }
                var file = source.file("skills/" + entry.name() + "/SKILL.md");
                var path = source.base() + "skills/" + entry.name() + "/SKILL.md";
                var text = text(source.root(), path, file);
                if (text != null) {
                    items.add(
                            described(
                                    Kind.SKILL,
                                    entry.name(),
                                    source,
                                    file,
                                    frontMatter(text, file)));
                }
            }
            return items;
        }

        private List<InventoryItem> agents() {
            var items = new ArrayList<InventoryItem>();
            for (var source : sources) {
                for (var path : reader.findFiles(source.root(), source.base() + "agents", ".md")) {
                    var file = source.file("agents/" + path);
                    var text = text(source.root(), source.base() + "agents/" + path, file);
                    if (text == null) {
                        continue;
                    }
                    var matter = frontMatter(text, file);
                    var name = matter.text("name");
                    if (name == null) {
                        problems.add(new Problem(file, "Subagent sem o campo obrigatório name."));
                    } else {
                        items.add(described(Kind.AGENT, name, source, file, matter));
                    }
                }
            }
            return Precedence.winnerPerName(items, Precedence.AGENTS);
        }

        private InventoryItem described(
                Kind kind, String name, Source source, String file, FrontMatter matter) {
            var description = matter.text("description");
            return item(
                    kind,
                    name,
                    source.scope(),
                    file,
                    description == null ? List.of() : List.of(Redactor.redact(description)),
                    null);
        }

        // MCP ----------------------------------------------------------------------------------

        private List<InventoryItem> mcp() {
            var items = new ArrayList<InventoryItem>();
            var projectServers = json(project, ".mcp.json", ".mcp.json");
            if (projectServers != null) {
                items.addAll(
                        McpReader.servers(
                                projectServers.get("mcpServers"), Scope.PROJECT, ".mcp.json"));
            }
            locations
                    .userConfig()
                    .ifPresent(file -> {
                        try {
                            var servers = mcpReader.readUserConfig(file, project);
                            items.addAll(
                                    McpReader.servers(
                                            servers.local(), Scope.LOCAL, "~/.claude.json"));
                            items.addAll(
                                    McpReader.servers(
                                            servers.user(), Scope.USER, "~/.claude.json"));
                        } catch (JacksonException e) {
                            problems.add(new Problem("~/.claude.json", invalidJson(e)));
                        }
                    });
            var resolved = Precedence.winnerPerName(items, Precedence.MCP);
            var managedRoot = locations.managed();
            var managed =
                    managedRoot
                            .map(root -> json(root, "managed-mcp.json", root + "/managed-mcp.json"))
                            .orElse(null);
            if (managed == null) {
                return resolved;
            }
            var result =
                    new ArrayList<>(
                            McpReader.servers(
                                    managed.get("mcpServers"),
                                    Scope.MANAGED,
                                    managedRoot.orElseThrow() + "/managed-mcp.json"));
            resolved.forEach(item ->
                    result.add(
                            item.with(
                                    Status.IGNORED,
                                    "A organização definiu uma lista exclusiva de"
                                            + " servidores.")));
            return result;
        }

        // Leitura ------------------------------------------------------------------------------

        private String text(Path root, String path, String label) {
            var content = reader.read(root, path, MAX_BYTES);
            if (content.problem() != null) {
                problems.add(new Problem(label, content.problem()));
            }
            return content.text();
        }

        private JsonNode json(Path root, String path, String label) {
            var text = text(root, path, label);
            if (text == null) {
                return null;
            }
            try {
                var node = json.readTree(text);
                if (node.isObject()) {
                    return node;
                }
                problems.add(new Problem(label, "O conteúdo não é um objeto JSON."));
            } catch (JacksonException e) {
                problems.add(new Problem(label, invalidJson(e)));
            }
            return null;
        }

        private FrontMatter frontMatter(String text, String label) {
            var matter = FrontMatter.parse(text);
            if (!matter.valid()) {
                problems.add(new Problem(label, "O cabeçalho YAML é inválido."));
            }
            return matter;
        }
    }

    /** Só a posição: a mensagem original pode citar o conteúdo. */
    private static String invalidJson(JacksonException e) {
        var location = e.getLocation();
        return location == null || location.getLineNr() < 1
                ? "JSON inválido."
                : "JSON inválido na linha " + location.getLineNr() + ".";
    }

    private static InventoryItem item(
            Kind kind, String name, Scope scope, String file, List<String> values, String note) {
        return new InventoryItem(kind, name, scope, file, Status.ACTIVE, values, note);
    }
}
