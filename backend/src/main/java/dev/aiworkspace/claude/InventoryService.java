package dev.aiworkspace.claude;

import dev.aiworkspace.claude.InventoryItem.Kind;
import dev.aiworkspace.claude.InventoryItem.Status;
import dev.aiworkspace.claude.SettingsReader.SettingsFile;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.Redactor;
import dev.aiworkspace.workspace.DirectoryEntry;
import dev.aiworkspace.workspace.SafeReader;
import java.nio.file.Files;
import java.nio.file.LinkOption;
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
    private final RegistryPolicy registry;

    InventoryService(
            ProjectService projects,
            ClaudeLocations locations,
            SafeReader reader,
            SettingsReader settingsReader,
            McpReader mcpReader,
            JsonMapper json,
            RegistryPolicy registry) {
        this.registry = registry;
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
            items.addAll(plugins(settings));
            items.addAll(named(Kind.OUTPUT_STYLE, "output-styles", ".md"));
            items.addAll(named(Kind.WORKFLOW, "workflows", ".js"));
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
            var policy = registry.values();
            addPolicy(files, policy.machine(), RegistryPolicy.MACHINE);
            var fromRegistry = !files.isEmpty();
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
            if (fromRegistry && files.size() > 1) {
                // Por padrão a primeira fonte com política vale sozinha.
                files.subList(1, files.size()).clear();
                problems.add(
                        new Problem(
                                "managed-settings.json",
                                "Há também uma política no registro do Windows, que vem antes. A"
                                        + " análise usa só a do registro; a organização pode ter"
                                        + " configurado a soma das duas."));
            }
            if (files.isEmpty()) {
                addPolicy(files, policy.user(), RegistryPolicy.USER);
            }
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

        private void addPolicy(List<SettingsFile> files, String text, String label) {
            if (text == null) {
                return;
            }
            var content = parse(text, label);
            if (content != null) {
                files.add(new SettingsFile(Scope.MANAGED, label, content));
            }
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
            for (var source : ancestors()) {
                skills.addAll(skills(source));
            }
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
            var outer = new ArrayList<InventoryItem>();
            ancestors().forEach(source -> addAgents(source, outer));
            sources.forEach(source -> addAgents(source, items));
            // Entre pastas do repositório, vale o mais próximo do projeto.
            var overridden = new ArrayList<InventoryItem>();
            for (var item : outer) {
                var closer =
                        items.stream()
                                .anyMatch(other ->
                                        other.scope() == Scope.PROJECT
                                                && other.name().equalsIgnoreCase(item.name()));
                if (closer) {
                    overridden.add(
                            item.with(Status.OVERRIDDEN, "Substituído por: pasta mais próxima"));
                } else {
                    items.add(item);
                }
            }
            var result = new ArrayList<>(Precedence.winnerPerName(items, Precedence.AGENTS));
            result.addAll(overridden);
            return result;
        }

        /**
         * Pastas acima do projeto até a raiz do repositório, da mais próxima para a mais distante.
         * Só dentro da pasta autorizada, e nada quando o projeto já é a raiz.
         */
        private List<Source> ancestors() {
            var result = new ArrayList<Source>();
            for (var folder : foldersDownToProject().reversed()) {
                if (!folder.equals(project)) {
                    result.add(new Source(Scope.PROJECT, folder, ".claude/", folder + "/.claude/"));
                }
                if (Files.exists(folder.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
                    return result;
                }
            }
            return List.of();
        }

        private void addAgents(Source source, List<InventoryItem> items) {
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

        // Plugins, estilos e workflows ---------------------------------------------------------

        private List<InventoryItem> named(Kind kind, String folder, String extension) {
            var items = new ArrayList<InventoryItem>();
            for (var source : sources) {
                if (source.scope() == Scope.MANAGED) {
                    continue;
                }
                for (var entry : reader.list(source.root(), source.base() + folder)) {
                    if (!entry.name().endsWith(extension)) {
                        continue;
                    }
                    var path = folder + "/" + entry.name();
                    var name =
                            entry.name().substring(0, entry.name().length() - extension.length());
                    if (extension.equals(".md")) {
                        var text = text(source.root(), source.base() + path, source.file(path));
                        if (text != null) {
                            var matter = frontMatter(text, source.file(path));
                            var own = matter.text("name");
                            items.add(
                                    described(
                                            kind,
                                            own == null ? name : own,
                                            source,
                                            source.file(path),
                                            matter));
                        }
                    } else {
                        items.add(
                                item(
                                        kind,
                                        name,
                                        source.scope(),
                                        source.file(path),
                                        List.of(),
                                        null));
                    }
                }
            }
            return Precedence.winnerPerName(items, Precedence.AGENTS);
        }

        /** O que os ajustes ligam ou desligam, e se está baixado nesta máquina. */
        private List<InventoryItem> plugins(List<SettingsFile> settings) {
            var installed =
                    locations
                            .personal()
                            .map(root ->
                                    json(
                                            root,
                                            "plugins/installed_plugins.json",
                                            "~/.claude/plugins/installed_plugins.json"))
                            .map(node -> node.path("plugins"))
                            .orElse(null);
            var items = new ArrayList<InventoryItem>();
            for (var file : settings) {
                for (var plugin : file.content().path("enabledPlugins").properties()) {
                    var values = new ArrayList<String>();
                    values.add(plugin.getValue().asBoolean(false) ? "ligado" : "desligado");
                    if (installed != null) {
                        var records = installed.path(plugin.getKey());
                        var record = records.isArray() ? records.path(0) : records;
                        values.add(
                                record.isObject()
                                        ? "versão "
                                                + record.path("version").asString("desconhecida")
                                        : "não instalado nesta máquina");
                    }
                    items.add(
                            item(
                                    Kind.PLUGIN,
                                    plugin.getKey(),
                                    file.scope(),
                                    file.name(),
                                    values,
                                    null));
                }
            }
            return Precedence.winnerPerName(items, Precedence.SETTINGS);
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
            return text == null ? null : parse(text, label);
        }

        private JsonNode parse(String text, String label) {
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
