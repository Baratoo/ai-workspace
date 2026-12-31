package dev.aiworkspace.claude;

import dev.aiworkspace.claude.InventoryItem.Kind;
import dev.aiworkspace.claude.InventoryItem.Status;
import dev.aiworkspace.shared.Redactor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Servidores MCP. Argumentos, variáveis e cabeçalhos costumam ter credenciais: deles saem só nomes
 * e quantidades.
 */
@Component
class McpReader {

    private final JsonMapper json;

    McpReader(JsonMapper json) {
        this.json = json;
    }

    record UserServers(JsonNode user, JsonNode local) {}

    /**
     * Lê {@code ~/.claude.json} em fluxo: tudo que não é {@code mcpServers} é pulado sem ser
     * guardado, porque o arquivo tem dados da conta.
     */
    UserServers readUserConfig(Path file, Path project) throws JacksonException {
        JsonNode user = json.createObjectNode();
        JsonNode local = json.createObjectNode();
        if (!Files.isRegularFile(file)) {
            return new UserServers(user, local);
        }
        try (var parser = json.createParser(file)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                return new UserServers(user, local);
            }
            while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
                var name = parser.currentName();
                parser.nextToken();
                if (name.equals("mcpServers")) {
                    user = parser.readValueAsTree();
                } else if (name.equals("projects")
                        && parser.currentToken() == JsonToken.START_OBJECT) {
                    local = readProject(parser, project, local);
                } else {
                    parser.skipChildren();
                }
            }
        }
        return new UserServers(user, local);
    }

    private static JsonNode readProject(JsonParser parser, Path project, JsonNode initial) {
        var servers = initial;
        while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
            var matches = normalize(parser.currentName()).equals(normalize(project.toString()));
            if (parser.nextToken() != JsonToken.START_OBJECT || !matches) {
                parser.skipChildren();
                continue;
            }
            while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
                var isServers = parser.currentName().equals("mcpServers");
                parser.nextToken();
                if (isServers) {
                    servers = parser.readValueAsTree();
                } else {
                    parser.skipChildren();
                }
            }
        }
        return servers;
    }

    private static String normalize(String path) {
        return path.replace('\\', '/').replaceAll("/+$", "").toLowerCase(Locale.ROOT);
    }

    static List<InventoryItem> servers(JsonNode servers, Scope scope, String file) {
        if (servers == null || !servers.isObject()) {
            return List.of();
        }
        return servers.propertyStream()
                .map(entry ->
                        new InventoryItem(
                                Kind.MCP,
                                entry.getKey(),
                                scope,
                                file,
                                Status.ACTIVE,
                                describe(entry.getValue()),
                                null))
                .toList();
    }

    private static List<String> describe(JsonNode server) {
        var values = new ArrayList<String>();
        var url = server.path("url").asString("");
        if (url.isBlank()) {
            var command = server.path("command").asString("");
            var arguments = server.path("args").size();
            values.add(
                    "programa: "
                            + Redactor.redact(command)
                            + (arguments == 0 ? "" : " (" + arguments + " argumentos)"));
        } else {
            values.add(server.path("type").asString("http") + ": " + SettingsReader.host(url));
        }
        names(values, "variáveis: ", server.get("env"));
        names(values, "cabeçalhos: ", server.get("headers"));
        return values;
    }

    private static void names(List<String> values, String label, JsonNode node) {
        if (node != null && node.isObject() && !node.isEmpty()) {
            values.add(label + String.join(", ", node.propertyNames()));
        }
    }
}
