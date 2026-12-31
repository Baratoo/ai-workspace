package dev.aiworkspace.config;

import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Redactor;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Regras de uma entrada de {@code mcpServers}: exibir sem segredos, alterar e validar. */
final class McpServers {

    private static final JsonMapper JSON = JsonMapper.shared();

    /** {@code ${NOME}} ou {@code ${NOME:-padrão}}, as duas formas documentadas. */
    private static final Pattern VARIABLE =
            Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_]*)(:-[^}]*)?}");

    private static final Set<String> REMOTE = Set.of("http", "streamable-http", "sse", "ws");

    private static final Set<String> KNOWN =
            Set.of("type", "command", "args", "url", "env", "headers");

    private McpServers() {}

    /**
     * @param env valor exibível de cada variável; {@code •••} quando está escrito no arquivo
     * @param extra outros campos, preservados e só editáveis no arquivo
     * @param variables usadas sem valor padrão: precisam existir no ambiente
     * @param literals campos com valor escrito direto, que podem ser segredos
     */
    record Server(
            String name,
            String type,
            String command,
            List<String> args,
            String url,
            Map<String, String> env,
            Map<String, String> headers,
            List<String> extra,
            List<String> variables,
            List<String> literals,
            List<String> problems) {}

    static Server describe(String name, JsonNode node) {
        var literals = new ArrayList<String>();
        var problems = new ArrayList<String>();
        try {
            requireValid(name, node);
        } catch (ApiException e) {
            problems.add(e.getBody().getDetail());
        }
        return new Server(
                name,
                type(node),
                Redactor.redact(node.path("command").asString("")),
                args(node.path("args")),
                Redactor.redact(node.path("url").asString("")),
                values("env", node.path("env"), literals),
                values("headers", node.path("headers"), literals),
                node.propertyNames().stream().filter(key -> !KNOWN.contains(key)).toList(),
                variables(node),
                literals,
                problems);
    }

    static String type(JsonNode node) {
        var type = node.path("type").asString("");
        return type.isEmpty() ? "stdio" : type.equals("streamable-http") ? "http" : type;
    }

    /** O valor que segue uma opção como {@code --token} também é escondido. */
    private static List<String> args(JsonNode node) {
        var result = new ArrayList<String>();
        var hideNext = false;
        for (var item : node) {
            var text = item.asString("");
            result.add(
                    hideNext && !VARIABLE.matcher(text).find()
                            ? Redactor.HIDDEN
                            : Redactor.redact(text));
            hideNext =
                    text.startsWith("-") && !text.contains("=") && Redactor.isSensitiveName(text);
        }
        return result;
    }

    private static Map<String, String> values(String field, JsonNode node, List<String> literals) {
        var result = new LinkedHashMap<String, String>();
        for (var entry : node.properties()) {
            var text = entry.getValue().asString("");
            var reference = isReference(text);
            if (!reference) {
                literals.add(field + "." + entry.getKey());
            }
            result.put(entry.getKey(), reference ? text : Redactor.HIDDEN);
        }
        return result;
    }

    /** Só variáveis e um prefixo de autenticação: nada do texto pode ser um segredo. */
    private static boolean isReference(String text) {
        var rest = text;
        for (var match : VARIABLE.matcher(text).results().toList()) {
            if (match.group(2) == null) {
                rest = rest.replace(match.group(), "");
            }
        }
        return !rest.equals(text) && rest.strip().matches("(?i)(bearer|basic|token)?");
    }

    static List<String> variables(JsonNode node) {
        var names = new TreeSet<String>();
        collect(node, names);
        return List.copyOf(names);
    }

    private static void collect(JsonNode node, Set<String> names) {
        if (node.isString()) {
            VARIABLE.matcher(node.asString())
                    .results()
                    .filter(match -> match.group(2) == null)
                    .forEach(match -> names.add(match.group(1)));
        }
        node.forEach(child -> collect(child, names));
    }

    /**
     * Aplica o formulário sobre a entrada existente.
     *
     * @param fields {@code •••} mantém o valor do arquivo; nulo ou vazio remove o campo
     */
    static ObjectNode merge(JsonNode current, Map<String, Object> fields) {
        var result = current == null ? JSON.createObjectNode() : (ObjectNode) current.deepCopy();
        var shown = current == null ? null : describe("x", current);
        fields.forEach((name, value) -> {
            switch (name) {
                case "type", "command", "url" -> {
                    var old =
                            shown == null
                                    ? null
                                    : name.equals("command")
                                            ? shown.command()
                                            : name.equals("url") ? shown.url() : shown.type();
                    put(result, name, value, old);
                }
                case "args" -> putArgs(result, value, shown);
                case "env", "headers" -> putValues(result, name, value);
                default ->
                        throw ApiException.rejected(
                                "INVALID_SERVER", "Campo não editável por aqui: " + name + ".");
            }
        });
        if (current != null) {
            requireSameDestination(current, result, fields);
        }
        return result;
    }

    /**
     * Um valor oculto não pode acompanhar uma troca de servidor sem que ninguém perceba: o segredo
     * iria para outro endereço ou outro programa.
     */
    private static void requireSameDestination(
            JsonNode before, JsonNode after, Map<String, Object> fields) {
        if (sameOrigin(before, after)) {
            return;
        }
        var kept = new ArrayList<String>();
        for (var field : List.of("env", "headers")) {
            for (var entry : after.path(field).properties()) {
                var typed =
                        fields.get(field) instanceof Map<?, ?> map
                                && !Redactor.HIDDEN.equals(map.get(entry.getKey()));
                if (!typed && !isReference(entry.getValue().asString(""))) {
                    kept.add(entry.getKey());
                }
            }
        }
        if (!kept.isEmpty()) {
            throw ApiException.rejected(
                    "HIDDEN_VALUES",
                    "O servidor mudou, e estes valores ocultos iriam para o novo destino: "
                            + String.join(", ", kept)
                            + ". Preencha de novo ou remova.");
        }
    }

    static boolean sameOrigin(JsonNode before, JsonNode after) {
        return destination(before).equals(destination(after));
    }

    /** O programa, ou a origem do endereço: mudar só o caminho mantém o mesmo servidor. */
    private static String destination(JsonNode node) {
        var url = node.path("url").asString("");
        try {
            var parsed = java.net.URI.create(url);
            if (parsed.getHost() != null) {
                url = parsed.getScheme() + "://" + parsed.getHost() + ":" + parsed.getPort();
                url = url.toLowerCase(java.util.Locale.ROOT);
            }
        } catch (IllegalArgumentException e) {
            // Com variáveis não é um endereço completo; o texto inteiro serve de comparação.
        }
        return node.path("command").asString("") + "\0" + url;
    }

    /** Campos que rodam algo ou que esta versão não conhece. */
    static List<String> warnings(String name, JsonNode node) {
        var result = new ArrayList<String>();
        var helper = node.path("headersHelper").asString("");
        if (!helper.isBlank()) {
            result.add(
                    "Servidor MCP "
                            + name
                            + " roda um comando para montar os cabeçalhos: "
                            + Redactor.redact(helper));
            CommandInspector.inspect(helper).forEach(risk -> result.add("Atenção: " + risk + "."));
        }
        var unknown =
                node.propertyNames().stream()
                        .filter(field -> !KNOWN.contains(field) && !field.equals("headersHelper"))
                        .toList();
        if (!unknown.isEmpty()) {
            result.add(
                    "O servidor MCP "
                            + name
                            + " tem campos que esta tela não mostra: "
                            + String.join(", ", unknown)
                            + ".");
        }
        return result;
    }

    private static void put(ObjectNode node, String name, Object value, String shown) {
        var text = value == null ? "" : value.toString().strip();
        if (text.isEmpty()) {
            node.remove(name);
        } else if (!text.equals(shown)) {
            requireNoSecret(name, text);
            node.put(name, text);
        }
    }

    private static void putArgs(ObjectNode node, Object value, Server shown) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            node.remove("args");
            return;
        }
        if (shown != null && list.equals(shown.args())) {
            return;
        }
        var texts = list.stream().map(String::valueOf).toList();
        var hideNext = false;
        for (var text : texts) {
            requireNoSecret("args", text);
            if (hideNext && !VARIABLE.matcher(text).find()) {
                throw secret("args");
            }
            hideNext =
                    text.startsWith("-") && !text.contains("=") && Redactor.isSensitiveName(text);
        }
        node.set("args", JSON.valueToTree(texts));
    }

    private static void putValues(ObjectNode node, String field, Object value) {
        if (!(value instanceof Map<?, ?> map) || map.isEmpty()) {
            node.remove(field);
            return;
        }
        var old = node.path(field);
        var result = JSON.createObjectNode();
        map.forEach((key, item) -> {
            var name = String.valueOf(key);
            var text = String.valueOf(item);
            if (text.equals(Redactor.HIDDEN)) {
                if (old.path(name).isMissingNode()) {
                    throw ApiException.rejected("INVALID_SERVER", "Falta o valor de " + name + ".");
                }
                result.set(name, old.path(name));
                return;
            }
            // Em cabeçalhos e nomes sensíveis, só variável; nos demais, texto comum é aceito.
            if (!isReference(text)
                    && (Redactor.isSensitiveName(name)
                            || field.equals("headers") && !name.equalsIgnoreCase("accept"))) {
                throw secret(name);
            }
            requireNoSecret(name, text);
            result.put(name, text);
        });
        node.set(field, result);
    }

    private static void requireNoSecret(String field, String text) {
        // O texto das variáveis é neutro; o que sobrar não pode parecer credencial.
        var rest = VARIABLE.matcher(text).replaceAll("x");
        if (text.contains(Redactor.HIDDEN) || !Redactor.redact(rest).equals(rest)) {
            if (!isReference(text)) {
                throw secret(field);
            }
        }
    }

    private static ApiException secret(String field) {
        return ApiException.rejected(
                "HAS_SECRET",
                "Não grave credenciais no arquivo. Em "
                        + field
                        + ", use uma variável de ambiente, como ${MEU_TOKEN}.");
    }

    /** Troca por variáveis os valores escritos no arquivo, para poder levá-los a outro lugar. */
    static ObjectNode withoutLiterals(String server, JsonNode node) {
        var result = (ObjectNode) node.deepCopy();
        for (var field : List.of("env", "headers")) {
            if (result.path(field) instanceof ObjectNode values) {
                for (var name : List.copyOf(values.propertyNames())) {
                    if (!isReference(values.path(name).asString(""))) {
                        var variable = field.equals("env") ? name : server + "_" + name;
                        values.put(
                                name,
                                "${"
                                        + variable.toUpperCase(java.util.Locale.ROOT)
                                                .replaceAll("[^A-Z0-9_]", "_")
                                                .replaceAll("^(?=\\d)", "_")
                                        + "}");
                    }
                }
            }
        }
        var shown = describe(server, result);
        if (!shown.args()
                        .equals(
                                result.path("args")
                                        .valueStream()
                                        .map(item -> item.asString(""))
                                        .toList())
                || !shown.url().equals(result.path("url").asString(""))
                || !shown.command().equals(result.path("command").asString(""))) {
            throw secret("args ou url");
        }
        // Campos que não conhecemos podem guardar credenciais, como oauth ou headersHelper.
        for (var name : shown.extra()) {
            var value = JSON.writeValueAsString(result.path(name));
            if (Redactor.isSensitiveName(name) || !Redactor.redact(value).equals(value)) {
                result.remove(name);
            }
        }
        return result;
    }

    static void requireName(String name) {
        if (name == null || !name.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")) {
            throw ApiException.rejected(
                    "INVALID_NAME",
                    "Use só letras sem acento, números, hífen e sublinhado, começando por letra ou número.");
        }
        if (name.equals("workspace")) {
            throw ApiException.rejected("INVALID_NAME", "Este nome é reservado pelo Claude Code.");
        }
    }

    static void requireValid(String name, JsonNode node) {
        requireName(name);
        if (!node.isObject()) {
            throw ApiException.rejected("INVALID_SERVER", "A entrada não é um objeto.");
        }
        var type = type(node);
        if (type.equals("stdio")) {
            if (node.path("command").asString("").isBlank()) {
                throw ApiException.rejected(
                        "INVALID_SERVER",
                        node.has("url")
                                ? "Tem endereço, mas falta o tipo: http, sse ou ws."
                                : "Falta o comando que inicia o servidor.");
            }
        } else if (!REMOTE.contains(type)) {
            throw ApiException.rejected(
                    "INVALID_SERVER", "Tipo de servidor desconhecido: " + type + ".");
        } else if (!node.path("url")
                .asString("")
                .matches(
                        type.equals("ws")
                                ? "(?i)(wss?://|\\$\\{).+"
                                : "(?i)(https?://|\\$\\{).+")) {
            throw ApiException.rejected("INVALID_SERVER", "O endereço do servidor não é válido.");
        }
    }
}
