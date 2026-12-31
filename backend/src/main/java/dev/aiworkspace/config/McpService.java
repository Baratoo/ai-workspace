package dev.aiworkspace.config;

import dev.aiworkspace.change.ChangeService;
import dev.aiworkspace.change.ChangeService.Preview;
import dev.aiworkspace.change.Draft;
import dev.aiworkspace.claude.InventoryItem;
import dev.aiworkspace.claude.InventoryService;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.config.ConfigFiles.ConfigFile;
import dev.aiworkspace.config.McpServers.Server;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.JsonText;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Servidores MCP. O arquivo do projeto é editado aqui; os escopos local e pessoal ficam em {@code
 * ~/.claude.json}, que tem dados da conta e só é alterado pelo comando oficial. Nenhum servidor é
 * iniciado.
 */
@Service
class McpService {

    private static final JsonMapper JSON = JsonMapper.shared();

    private final ConfigFiles files;
    private final ChangeService changes;
    private final InventoryService inventory;
    private final ProjectService projects;

    McpService(
            ConfigFiles files,
            ChangeService changes,
            InventoryService inventory,
            ProjectService projects) {
        this.files = files;
        this.changes = changes;
        this.inventory = inventory;
        this.projects = projects;
    }

    /**
     * @param items todos os escopos, com quem vale; @param servers os de {@code .mcp.json}
     */
    record Mcp(String hash, String problem, List<Server> servers, List<InventoryItem> items) {}

    Mcp list(String projectId) {
        var file = files.mcp(projectId);
        var servers = new ArrayList<Server>();
        if (file.json() != null) {
            for (var entry : file.json().root().path("mcpServers").properties()) {
                servers.add(McpServers.describe(entry.getKey(), entry.getValue()));
            }
        }
        return new Mcp(
                file.hash(),
                file.problem(),
                servers,
                inventory.read(projectId).items().stream()
                        .filter(item -> item.kind() == InventoryItem.Kind.MCP)
                        .toList());
    }

    /**
     * @param current nome antes da edição; nulo para criar
     */
    Preview planSave(
            String projectId,
            String current,
            String name,
            Map<String, Object> fields,
            String baseHash) {
        var file = files.mcp(projectId);
        ConfigFiles.requireSame(file, baseHash);
        var json = file.require();
        var old = current == null ? null : find(json, current);
        if (!name.equals(current) && json.root().path("mcpServers").has(name)) {
            throw ApiException.conflict("ALREADY_EXISTS", "Já existe um servidor com este nome.");
        }
        var node = McpServers.merge(old, fields);
        McpServers.requireValid(name, node);
        var after = current == null || current.equals(name) ? json : json.remove(path(current));
        return plan(
                projectId,
                current == null ? "mcp.create" : "mcp.update",
                (current == null ? "Adicionar servidor " : "Alterar servidor ") + name,
                file,
                after.set(path(name), node),
                node);
    }

    Preview planRemove(String projectId, String name) {
        var file = files.mcp(projectId);
        var json = file.require();
        find(json, name);
        return plan(
                projectId,
                "mcp.remove",
                "Remover servidor " + name,
                file,
                json.remove(path(name)),
                null);
    }

    Preview planCopy(String projectId, String name, String targetId, boolean replace) {
        var source = McpServers.withoutLiterals(name, find(files.mcp(projectId).require(), name));
        McpServers.requireValid(name, source);
        var file = files.mcp(targetId);
        var json = file.require();
        if (json.root().path("mcpServers").has(name) && !replace) {
            throw ApiException.conflict(
                    "ALREADY_EXISTS", "O destino já tem um servidor com este nome.");
        }
        return plan(
                targetId,
                "mcp.copy",
                "Copiar servidor " + name,
                file,
                json.set(path(name), source),
                source);
    }

    private Preview plan(
            String projectId,
            String type,
            String title,
            ConfigFile file,
            JsonText after,
            JsonNode server) {
        var warnings = new ArrayList<String>();
        if (server != null) {
            warnings.addAll(McpServers.warnings("deste projeto", server));
            if (McpServers.type(server).equals("stdio")) {
                warnings.add(
                        "O Claude Code vai iniciar este programa no seu computador depois que você"
                                + " aprovar o servidor.");
                CommandInspector.inspect(commandLine(server))
                        .forEach(risk -> warnings.add("Atenção: " + risk + "."));
            }
            var variables = McpServers.variables(server);
            if (!variables.isEmpty()) {
                warnings.add(
                        "Defina no Windows, antes de abrir o Claude Code: "
                                + String.join(", ", variables)
                                + ".");
            }
        }
        return changes.plan(
                Draft.of(
                                type,
                                projectId,
                                title,
                                List.of(
                                        files.change(
                                                new ConfigTarget(Scope.PROJECT, projectId),
                                                file,
                                                after)))
                        .warn(warnings));
    }

    static String commandLine(JsonNode server) {
        return server.path("command").asString("")
                + " "
                + String.join(
                        " ",
                        server.path("args").valueStream().map(item -> item.asString("")).toList());
    }

    // Comando oficial
    // ------------------------------------------------------------------------------

    /**
     * O que o processo principal vai executar, depois da confirmação nativa.
     *
     * @param arguments entregues em lista ao executável, sem shell
     * @param url quando o teste é só um pedido HTTP, sem credenciais e sem o comando
     * @param directory o escopo local pertence à pasta em que o comando roda
     */
    record Command(List<String> arguments, String directory, String summary, String url) {}

    Command add(String projectId, Scope scope, String name, Map<String, Object> fields) {
        var node = McpServers.merge(null, fields);
        McpServers.requireValid(name, node);
        return command(
                projectId,
                scope,
                List.of(
                        "mcp",
                        "add-json",
                        "--scope",
                        label(scope),
                        name,
                        JSON.writeValueAsString(node)));
    }

    Command remove(String projectId, Scope scope, String name) {
        requireListed(projectId, scope, name);
        return command(projectId, scope, List.of("mcp", "remove", "--scope", label(scope), name));
    }

    /** Conecta de verdade: o Claude Code inicia o programa ou acessa o endereço. */
    Command check(String projectId, Scope scope, String name) {
        requireListed(projectId, scope, name);
        if (scope == Scope.PROJECT) {
            var server = find(files.mcp(projectId).require(), name);
            McpServers.requireValid(name, server);
            var url = server.path("url").asString("");
            if (!McpServers.type(server).equals("stdio") && !McpServers.type(server).equals("ws")) {
                if (url.contains("${")) {
                    throw ApiException.rejected(
                            "HAS_VARIABLES",
                            "O endereço usa variáveis de ambiente. Confira com claude mcp get "
                                    + name
                                    + ".");
                }
                return new Command(List.of(), projects.root(projectId).toString(), name, url);
            }
        }
        return command(projectId, scope, List.of("mcp", "get", name));
    }

    private Command command(String projectId, Scope scope, List<String> arguments) {
        return new Command(
                arguments,
                projects.root(projectId).toString(),
                "claude " + String.join(" ", arguments),
                null);
    }

    private void requireListed(String projectId, Scope scope, String name) {
        // O nome vira argumento: só vale o que existe e não pode ser lido como opção.
        if (name.startsWith("-")
                || list(projectId).items().stream()
                        .noneMatch(item -> item.scope() == scope && item.name().equals(name))) {
            throw ApiException.notFound("Servidor não encontrado.");
        }
    }

    private static String label(Scope scope) {
        return switch (scope) {
            case LOCAL -> "local";
            case USER -> "user";
            default ->
                    throw ApiException.rejected(
                            "INVALID_SCOPE", "Este escopo não é alterado pelo comando claude.");
        };
    }

    private static JsonNode find(JsonText json, String name) {
        var node = json.root().path("mcpServers").path(name);
        if (node.isMissingNode()) {
            throw ApiException.notFound("Servidor não encontrado.");
        }
        return node;
    }

    private static List<String> path(String name) {
        return List.of("mcpServers", name);
    }
}
