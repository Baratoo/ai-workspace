package dev.aiworkspace.config;

import dev.aiworkspace.change.FileChange;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.claude.SettingsKeys;
import dev.aiworkspace.claude.SettingsKeys.Kind;
import dev.aiworkspace.config.ConfigFiles.ConfigFile;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.JsonText;
import dev.aiworkspace.shared.Redactor;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Hooks, permissões, ajustes e servidores MCP do projeto como peças soltas, que podem ser levadas a
 * outro. Uma peça com possível credencial nunca sai daqui.
 */
@Component
public class ConfigItems {

    private static final JsonMapper JSON = JsonMapper.shared();
    private static final List<String> LISTS = List.of("deny", "ask", "allow");

    private static final Set<String> COMMAND_KEYS =
            Set.of(
                    "apiKeyHelper",
                    "awsAuthRefresh",
                    "awsCredentialExport",
                    "customHeadersHelper",
                    "gcpAuthRefresh",
                    "otelHeadersHelper",
                    "statusLine",
                    "subagentStatusLine",
                    "fileSuggestion");

    public enum Type {
        HOOK,
        PERMISSION,
        SETTING,
        MCP
    }

    /**
     * @param problem por que não pode ser levada; o conteúdo vem nulo
     */
    public record Piece(Type type, String key, JsonNode content, String problem) {}

    private final ConfigFiles files;
    private final SettingsKeys keys;
    private final SettingsService settings;

    ConfigItems(ConfigFiles files, SettingsKeys keys, SettingsService settings) {
        this.files = files;
        this.keys = keys;
        this.settings = settings;
    }

    public List<Piece> read(String projectId) {
        var pieces = new ArrayList<Piece>();
        var file = files.settings(target(projectId));
        if (file.problem() != null) {
            pieces.add(new Piece(Type.SETTING, file.path(), null, file.problem()));
        } else {
            readSettings(file.json().root(), pieces);
        }
        var mcp = files.mcp(projectId);
        if (mcp.problem() != null) {
            pieces.add(new Piece(Type.MCP, mcp.path(), null, mcp.problem()));
        } else {
            for (var server : mcp.json().root().path("mcpServers").properties()) {
                add(
                        pieces,
                        Type.MCP,
                        server.getKey(),
                        () -> {
                            McpServers.requireValid(server.getKey(), server.getValue());
                            return McpServers.withoutLiterals(server.getKey(), server.getValue());
                        });
            }
        }
        return pieces;
    }

    private void readSettings(JsonNode root, List<Piece> pieces) {
        for (var event : root.path("hooks").properties()) {
            for (var group : event.getValue()) {
                for (var handler : group.path("hooks")) {
                    var content = JSON.createObjectNode();
                    content.put("event", event.getKey());
                    content.put("matcher", group.path("matcher").asString(""));
                    content.set("handler", handler);
                    add(pieces, Type.HOOK, hookKey(content), () -> content);
                }
            }
        }
        for (var list : LISTS) {
            for (var rule : root.path("permissions").path(list)) {
                var content = JSON.createObjectNode();
                content.put("list", list);
                content.put("rule", rule.asString(""));
                add(pieces, Type.PERMISSION, permissionKey(content), () -> content);
            }
        }
        flatten("", root, (key, value) -> add(pieces, Type.SETTING, key, () -> value));
    }

    private void flatten(String prefix, JsonNode node, BiConsumer<String, JsonNode> found) {
        for (var entry : node.properties()) {
            var name = prefix + entry.getKey();
            var value = entry.getValue();
            var rule = keys.find(name);
            if (name.equals("hooks")
                    || name.equals("$schema")
                    || name.matches("permissions\\.(deny|ask|allow)")) {
                continue;
            }
            if (value.isObject() && rule != null && rule.kind() == Kind.MAP) {
                for (var child : value.properties()) {
                    found.accept(name + "." + child.getKey(), child.getValue());
                }
            } else if (value.isObject() && keys.hasChildren(name)) {
                flatten(name + ".", value, found);
            } else {
                found.accept(name, value);
            }
        }
    }

    private void add(List<Piece> pieces, Type type, String key, Supplier<JsonNode> read) {
        try {
            var content = read.get();
            requireValid(type, key, content);
            pieces.add(new Piece(type, key, content, null));
        } catch (ApiException e) {
            // A chave pode citar a própria credencial, como em uma regra de permissão.
            pieces.add(new Piece(type, Redactor.redact(key), null, e.getBody().getDetail()));
        }
    }

    /** Vale para o que é lido de um projeto e para o que chega de um arquivo de terceiros. */
    public void requireValid(Type type, String key, JsonNode content) {
        switch (type) {
            case HOOK -> {
                if (!(content.path("handler") instanceof ObjectNode handler)
                        || !key.equals(hookKey(content))) {
                    throw invalid(key);
                }
                HookService.requireValid(content.path("event").asString(""), handler.deepCopy());
                if (HookService.hasHidden(handler)) {
                    throw secret();
                }
            }
            case PERMISSION -> {
                if (!LISTS.contains(content.path("list").asString(""))
                        || !key.equals(permissionKey(content))) {
                    throw invalid(key);
                }
                var rule = content.path("rule").asString("");
                SettingsService.requirePermission(rule);
                requireNoSecret("", content.path("rule"));
            }
            case SETTING -> {
                if (key.equals("env") || key.startsWith("env.")) {
                    throw ApiException.rejected(
                            "HAS_SECRET",
                            "Variáveis de ambiente não são levadas, porque o valor pode ser um"
                                    + " segredo.");
                }
                // Uma lista inteira trocaria as regras do destino; elas vão uma a uma.
                if (key.matches("permissions\\.(deny|ask|allow)")) {
                    throw invalid(key);
                }
                settings.requireSetting(target(null), key, content);
                requireNoSecret(key, content);
            }
            case MCP -> {
                McpServers.requireValid(key, content);
                if (!McpServers.withoutLiterals(key, content).equals(content)) {
                    throw secret();
                }
            }
        }
    }

    private static void requireNoSecret(String name, JsonNode value) {
        if (value.isString()) {
            var text = value.asString();
            if (Redactor.isSensitiveName(name) || !Redactor.redact(text).equals(text)) {
                throw secret();
            }
        } else if (value.isObject()) {
            value.properties().forEach(field -> requireNoSecret(field.getKey(), field.getValue()));
        } else {
            value.forEach(item -> requireNoSecret(name, item));
        }
    }

    private static ApiException secret() {
        return ApiException.rejected("HAS_SECRET", "Parece ter uma credencial.");
    }

    private static ApiException invalid(String key) {
        return ApiException.rejected("INVALID_ITEM", "Item inválido: " + key + ".");
    }

    private static String hookKey(JsonNode content) {
        return content.path("event").asString("")
                + ":"
                + content.path("matcher").asString("")
                + ":"
                + HookService.print(content.path("handler")).substring(0, 12);
    }

    private static String permissionKey(JsonNode content) {
        return content.path("list").asString("") + ":" + content.path("rule").asString("");
    }

    // Destino
    // --------------------------------------------------------------------------------------

    /** Arquivos do destino em memória: as peças entram uma a uma e saem como mudanças. */
    public final class Workspace {

        private final String projectId;
        private final ConfigFile settingsFile;
        private final ConfigFile mcpFile;
        private JsonText settingsText;
        private JsonText mcpText;

        private Workspace(String projectId) {
            this.projectId = projectId;
            this.settingsFile = files.settings(target(projectId));
            this.mcpFile = files.mcp(projectId);
            this.settingsText = settingsFile.json();
            this.mcpText = mcpFile.json();
        }

        /** O que o destino tem com a mesma chave, ou nulo. */
        public JsonNode current(Type type, String key, JsonNode content) {
            if (type == Type.MCP) {
                return mcpText == null
                        ? null
                        : comparable(key, existing(mcpText.root(), List.of("mcpServers", key)));
            }
            if (settingsText == null) {
                return null;
            }
            var root = settingsText.root();
            return switch (type) {
                case HOOK -> hasHook(root, content) ? content : null;
                case PERMISSION ->
                        root.path("permissions")
                                        .path(content.path("list").asString(""))
                                        .valueStream()
                                        .anyMatch(rule -> rule.equals(content.path("rule")))
                                ? content
                                : null;
                default -> existing(root, settings.path(key));
            };
        }

        public void put(Type type, String key, JsonNode content) {
            if (type == Type.MCP) {
                mcpFile.require();
                mcpText = mcpText.set(List.of("mcpServers", key), content);
                return;
            }
            settingsFile.require();
            settingsText =
                    switch (type) {
                        case HOOK ->
                                HookService.add(
                                        settingsText,
                                        content.path("event").asString(),
                                        content.path("matcher").asString(""),
                                        (ObjectNode) content.path("handler"));
                        case PERMISSION -> {
                            var path = List.of("permissions", content.path("list").asString());
                            var list = existing(settingsText.root(), path);
                            var rules =
                                    list == null
                                            ? JSON.createArrayNode()
                                            : (ArrayNode) list.deepCopy();
                            rules.add(content.path("rule"));
                            yield settingsText.set(path, rules);
                        }
                        default -> settingsText.set(settings.path(key), content);
                    };
        }

        public List<FileChange> changes() {
            var result = new ArrayList<FileChange>();
            if (settingsText != settingsFile.json()) {
                result.add(files.change(target(projectId), settingsFile, settingsText));
            }
            if (mcpText != mcpFile.json()) {
                result.add(files.change(target(projectId), mcpFile, mcpText));
            }
            return result;
        }
    }

    public Workspace open(String projectId) {
        return new Workspace(projectId);
    }

    /** Como a peça sairia daqui: sem isto, um valor escrito no arquivo pareceria diferença. */
    private static JsonNode comparable(String name, JsonNode server) {
        try {
            return server == null || !server.isObject()
                    ? server
                    : McpServers.withoutLiterals(name, server);
        } catch (ApiException e) {
            return server;
        }
    }

    /** Ajustes cujo valor é um comando que o Claude Code executa. */
    static boolean runsCommand(String key) {
        return COMMAND_KEYS.contains(key);
    }

    static String command(String key, JsonNode value) {
        return !runsCommand(key)
                ? ""
                : value.isString() ? value.asString() : value.path("command").asString("");
    }

    /** O que o usuário precisa saber antes de aceitar esta peça. */
    public static List<String> warnings(Type type, String key, JsonNode content) {
        if (key.startsWith("enabledPlugins") || key.startsWith("extraKnownMarketplaces")) {
            return List.of(
                    "Plugins podem trazer hooks, subagents e servidores MCP de terceiros: "
                            + key
                            + ".");
        }
        var command =
                switch (type) {
                    case HOOK -> HookService.action(content.path("handler"));
                    case MCP -> McpService.commandLine(content);
                    case SETTING -> command(key, content);
                    case PERMISSION -> "";
                };
        var warnings = new ArrayList<String>();
        var variables = type == Type.MCP ? McpServers.variables(content) : List.<String>of();
        if (!variables.isEmpty()) {
            warnings.add(
                    "O servidor MCP "
                            + key
                            + " usa variáveis de ambiente que precisam existir no computador: "
                            + String.join(", ", variables)
                            + ".");
        }
        if (type == Type.MCP) {
            warnings.addAll(McpServers.warnings(key, content));
        }
        if (command.isBlank()) {
            return warnings;
        }
        warnings.add(
                switch (type) {
                            case HOOK ->
                                    "Hook que vai rodar sozinho em "
                                            + content.path("event").asString();
                            case MCP -> "Servidor MCP " + key;
                            default -> "Ajuste que roda um comando, " + key;
                        }
                        + ": "
                        + command);
        CommandInspector.inspect(command).forEach(risk -> warnings.add("Atenção: " + risk + "."));
        return warnings;
    }

    /** Comando, endereço ou valor, em uma linha curta. */
    public static String detail(Type type, JsonNode content) {
        var text =
                switch (type) {
                    case HOOK -> HookService.action(content.path("handler"));
                    case MCP ->
                            content.has("url")
                                    ? content.path("url").asString("")
                                    : McpService.commandLine(content);
                    case SETTING ->
                            content.isString()
                                    ? content.asString()
                                    : JSON.writeValueAsString(content);
                    case PERMISSION -> "";
                };
        var line = Redactor.redact(text.strip().replaceAll("\\s+", " "));
        return line.isEmpty() ? null : line.length() > 160 ? line.substring(0, 160) + "…" : line;
    }

    private static boolean hasHook(JsonNode root, JsonNode content) {
        for (var group : root.path("hooks").path(content.path("event").asString(""))) {
            if (group.path("matcher").asString("").equals(content.path("matcher").asString(""))
                    && group.path("hooks")
                            .valueStream()
                            .anyMatch(handler -> handler.equals(content.path("handler")))) {
                return true;
            }
        }
        return false;
    }

    private static JsonNode existing(JsonNode root, List<String> path) {
        return SettingsService.at(root, path);
    }

    private static ConfigTarget target(String projectId) {
        return new ConfigTarget(Scope.PROJECT, projectId);
    }
}
