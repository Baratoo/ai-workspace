package dev.aiworkspace.history;

import dev.aiworkspace.change.ChangeService;
import dev.aiworkspace.history.AiChange.Action;
import dev.aiworkspace.history.AiChange.Kind;
import dev.aiworkspace.shared.Redactor;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Diferença entre duas versões de settings.json ou .mcp.json, descrita pelo significado. */
final class ConfigDiff {

    /** Tudo sob env e headers, em qualquer nível: o valor pode ser uma credencial. */
    private static final Pattern HIDDEN_PARENT = Pattern.compile("(^|\\.)(env|headers)\\.");

    private static final JsonMapper JSON = JsonMapper.shared();

    private ConfigDiff() {}

    static List<AiChange> settings(String file, byte[] before, byte[] after) {
        var old = parse(before);
        var now = parse(after);
        if (old == null || now == null) {
            return List.of(unreadable(Kind.SETTING, file, before, after));
        }
        var changes = new ArrayList<AiChange>();
        hooks(file, old.path("hooks"), now.path("hooks"), changes);
        for (var list : List.of("allow", "ask", "deny", "additionalDirectories")) {
            permissions(
                    file,
                    list,
                    old.path("permissions").path(list),
                    now.path("permissions").path(list),
                    changes);
        }
        values(file, "", old, now, changes);
        return changes;
    }

    static List<AiChange> mcp(String file, byte[] before, byte[] after) {
        var old = parse(before);
        var now = parse(after);
        if (old == null || now == null) {
            return List.of(unreadable(Kind.MCP, file, before, after));
        }
        var changes = new ArrayList<AiChange>();
        compare(
                fields(old.path("mcpServers")),
                fields(now.path("mcpServers")),
                (name, action, a, b) ->
                        changes.add(
                                new AiChange(
                                        Kind.MCP,
                                        action,
                                        name,
                                        action == Action.MODIFIED ? changedFields(a, b) : List.of(),
                                        List.of(file))));
        return changes;
    }

    private static void hooks(
            String file, JsonNode before, JsonNode after, List<AiChange> changes) {
        var old = handlers(before);
        var now = handlers(after);
        for (var event : union(old, now)) {
            var removed = new ArrayList<>(old.getOrDefault(event, List.of()));
            var added = new ArrayList<>(now.getOrDefault(event, List.of()));
            now.getOrDefault(event, List.of()).forEach(removed::remove);
            old.getOrDefault(event, List.of()).forEach(added::remove);
            for (var hook : added) {
                changes.add(
                        new AiChange(Kind.HOOK, Action.ADDED, event, List.of(hook), List.of(file)));
            }
            for (var hook : removed) {
                changes.add(
                        new AiChange(
                                Kind.HOOK, Action.REMOVED, event, List.of(hook), List.of(file)));
            }
        }
    }

    /** Uma linha por manipulador: "Bash → command: node x.mjs". */
    private static Map<String, List<String>> handlers(JsonNode hooks) {
        var result = new LinkedHashMap<String, List<String>>();
        fields(hooks)
                .forEach((event, groups) -> {
                    var lines = new ArrayList<String>();
                    for (var group : groups) {
                        var matcher = group.path("matcher").asString("");
                        for (var hook : group.path("hooks")) {
                            var type = hook.path("type").asString("");
                            var action =
                                    hook.path("command")
                                            .asString(
                                                    hook.path("url")
                                                            .asString(
                                                                    hook.path("prompt")
                                                                            .asString(
                                                                                    hook.path(
                                                                                                    "tool")
                                                                                            .asString(
                                                                                                    ""))));
                            lines.add(
                                    (matcher.isBlank() ? "" : matcher + " → ")
                                            + type
                                            + ": "
                                            + Redactor.redact(action));
                        }
                    }
                    result.put(event, lines);
                });
        return result;
    }

    private static void permissions(
            String file, String list, JsonNode before, JsonNode after, List<AiChange> changes) {
        var old = texts(before);
        var now = texts(after);
        now.stream()
                .filter(rule -> !old.contains(rule))
                .forEach(rule -> changes.add(permission(file, list, Action.ADDED, rule)));
        old.stream()
                .filter(rule -> !now.contains(rule))
                .forEach(rule -> changes.add(permission(file, list, Action.REMOVED, rule)));
    }

    private static AiChange permission(String file, String list, Action action, String rule) {
        return new AiChange(
                Kind.PERMISSION, action, list, List.of(Redactor.redact(rule)), List.of(file));
    }

    /** Demais chaves. Objetos são abertos, para dizer qual campo mudou. */
    private static void values(
            String file, String prefix, JsonNode before, JsonNode after, List<AiChange> changes) {
        compare(
                fields(before),
                fields(after),
                (key, action, old, now) -> {
                    var name = prefix + key;
                    if (name.equals("hooks")
                            || name.equals("$schema")
                            || List.of(
                                            "permissions.allow",
                                            "permissions.ask",
                                            "permissions.deny",
                                            "permissions.additionalDirectories")
                                    .contains(name)) {
                        return;
                    }
                    if ((old == null || old.isObject()) && (now == null || now.isObject())) {
                        values(
                                file,
                                name + ".",
                                old == null ? JSON.createObjectNode() : old,
                                now == null ? JSON.createObjectNode() : now,
                                changes);
                        return;
                    }
                    changes.add(
                            new AiChange(
                                    Kind.SETTING,
                                    action,
                                    name,
                                    describe(name, old, now),
                                    List.of(file)));
                });
    }

    private static List<String> describe(String name, JsonNode before, JsonNode after) {
        if (HIDDEN_PARENT.matcher(name).find() || Redactor.isSensitiveName(name)) {
            return List.of("valor oculto");
        }
        if (before == null || after == null) {
            return List.of(show(before == null ? after : before));
        }
        var old = show(before);
        var now = show(after);
        return List.of(old.equals(now) ? "valor oculto" : old + " → " + now);
    }

    private static String show(JsonNode value) {
        // Uma lista pode trazer objetos com env ou cabeçalhos; a máscara de JSON trata os dois.
        var text =
                value.isString()
                        ? Redactor.redact(value.asString())
                        : value.isContainer()
                                ? ChangeService.maskJson("{\"\":" + value + "}")
                                : value.toString();
        if (value.isContainer()) {
            text = text.substring(4, text.length() - 1);
        }
        return text.length() > 200 ? text.substring(0, 200) + "…" : text;
    }

    private static List<String> changedFields(JsonNode before, JsonNode after) {
        var names = new ArrayList<String>();
        compare(fields(before), fields(after), (name, action, a, b) -> names.add(name));
        return List.of("mudou: " + String.join(", ", names));
    }

    private interface Difference {
        void found(String name, Action action, JsonNode before, JsonNode after);
    }

    private static void compare(
            Map<String, JsonNode> before, Map<String, JsonNode> after, Difference difference) {
        for (var name : union(before, after)) {
            var old = before.get(name);
            var now = after.get(name);
            if (!Objects.equals(old, now)) {
                difference.found(
                        name,
                        old == null ? Action.ADDED : now == null ? Action.REMOVED : Action.MODIFIED,
                        old,
                        now);
            }
        }
    }

    private static List<String> union(Map<String, ?> a, Map<String, ?> b) {
        var names = new java.util.LinkedHashSet<>(a.keySet());
        names.addAll(b.keySet());
        return List.copyOf(names);
    }

    private static Map<String, JsonNode> fields(JsonNode node) {
        var result = new LinkedHashMap<String, JsonNode>();
        if (node.isObject()) {
            node.properties().forEach(field -> result.put(field.getKey(), field.getValue()));
        }
        return result;
    }

    private static List<String> texts(JsonNode node) {
        return node.isArray()
                ? node.valueStream().map(item -> item.asString("")).toList()
                : List.of();
    }

    /** Arquivo ausente ou vazio vale como objeto vazio; nulo é conteúdo que não dá para ler. */
    private static JsonNode parse(byte[] content) {
        if (content == null || content.length == 0) {
            return JSON.createObjectNode();
        }
        try {
            var text = new String(content, StandardCharsets.UTF_8);
            var node = JSON.readTree(text.startsWith("\uFEFF") ? text.substring(1) : text);
            return node.isObject() ? node : null;
        } catch (JacksonException e) {
            return null;
        }
    }

    private static AiChange unreadable(Kind kind, String file, byte[] before, byte[] after) {
        return new AiChange(
                kind,
                before == null ? Action.ADDED : after == null ? Action.REMOVED : Action.MODIFIED,
                file.substring(file.lastIndexOf('/') + 1),
                List.of("JSON inválido em uma das versões"),
                List.of(file));
    }
}
