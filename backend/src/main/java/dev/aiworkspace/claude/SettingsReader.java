package dev.aiworkspace.claude;

import dev.aiworkspace.claude.InventoryItem.Kind;
import dev.aiworkspace.claude.InventoryItem.Status;
import dev.aiworkspace.shared.Redactor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Transforma arquivos settings.json em itens, com precedência resolvida e sem segredos. */
@Component
class SettingsReader {

    private static final String MAP_NOTE =
            "O objeto existe em mais de um escopo e a documentação não diz como são combinados.";

    private final SettingsKeys keys;

    SettingsReader(SettingsKeys keys) {
        this.keys = keys;
    }

    record SettingsFile(Scope scope, String name, JsonNode content) {}

    List<InventoryItem> settings(List<SettingsFile> files) {
        var items = new ArrayList<InventoryItem>();
        var owners = new HashMap<String, Integer>();
        for (var file : files) {
            flatten(file, "", file.content(), items, owners);
        }
        return Precedence.settings(items, name -> keys.find(ruleName(name))).stream()
                .map(item -> resolveMapEntry(item, owners))
                .toList();
    }

    /** Hooks de todos os escopos se somam, salvo quando desligados. */
    List<InventoryItem> hooks(List<SettingsFile> files) {
        var disabled = winner(files, "disableAllHooks");
        var onlyManaged =
                files.stream()
                        .filter(file -> file.scope() == Scope.MANAGED)
                        .anyMatch(file -> isTrue(file.content().get("allowManagedHooksOnly")));
        var items = new ArrayList<InventoryItem>();
        for (var file : files) {
            for (var event : properties(file.content().get("hooks"))) {
                for (var group : event.getValue()) {
                    for (var hook : group.path("hooks")) {
                        items.add(hook(file, event.getKey(), group, hook));
                    }
                }
            }
        }
        return Precedence.combined(items).stream()
                .map(item -> {
                    if (item.scope() != Scope.MANAGED && onlyManaged) {
                        return item.with(Status.IGNORED, "A organização só permite os hooks dela.");
                    }
                    if (disabled.isPresent()
                            && isTrue(disabled.get().content().get("disableAllHooks"))
                            && (item.scope() != Scope.MANAGED
                                    || disabled.get().scope() == Scope.MANAGED)) {
                        return item.with(
                                Status.IGNORED,
                                "Desligado por disableAllHooks em " + disabled.get().name() + ".");
                    }
                    return item;
                })
                .toList();
    }

    private void flatten(
            SettingsFile file,
            String prefix,
            JsonNode node,
            List<InventoryItem> items,
            Map<String, Integer> owners) {
        for (var entry : properties(node)) {
            var name = prefix + entry.getKey();
            var value = entry.getValue();
            var rule = keys.find(name);
            if (name.equals("hooks") || name.equals("$schema")) {
                continue; // hooks têm uma seção própria
            }
            if (value.isObject() && rule != null && rule.kind() == SettingsKeys.Kind.MAP) {
                owners.merge(name, 1, Integer::sum);
                for (var child : properties(value)) {
                    var hidden = name.equals("env");
                    items.add(
                            item(
                                    file,
                                    name + "." + child.getKey(),
                                    hidden
                                            ? List.of(Redactor.HIDDEN)
                                            : describe(child.getKey(), child.getValue())));
                }
            } else if (value.isObject() && keys.hasChildren(name)) {
                flatten(file, name + ".", value, items, owners);
            } else {
                items.add(item(file, name, describe(entry.getKey(), value)));
            }
        }
    }

    /** "env.X" segue a regra de "env". */
    private String ruleName(String name) {
        if (keys.find(name) != null) {
            return name;
        }
        for (var dot = name.lastIndexOf('.'); dot > 0; dot = name.lastIndexOf('.', dot - 1)) {
            var parent = keys.find(name.substring(0, dot));
            if (parent != null) {
                return parent.kind() == SettingsKeys.Kind.MAP ? name.substring(0, dot) : name;
            }
        }
        return name;
    }

    private InventoryItem resolveMapEntry(InventoryItem item, Map<String, Integer> owners) {
        var parent = ruleName(item.name());
        return owners.getOrDefault(parent, 1) > 1 && item.status() != Status.IGNORED
                ? item.with(Status.UNVERIFIED, MAP_NOTE)
                : item;
    }

    private static InventoryItem hook(
            SettingsFile file, String event, JsonNode group, JsonNode hook) {
        var type = hook.path("type").asString("");
        var action =
                switch (type) {
                    case "command" -> hook.path("command").asString("");
                    case "http" -> host(hook.path("url").asString(""));
                    default -> "";
                };
        var matcher = group.path("matcher").asString("");
        var values = new ArrayList<String>();
        values.add(action.isBlank() ? type : type + ": " + Redactor.redact(action));
        if (!matcher.isBlank()) {
            values.add("quando: " + matcher);
        }
        return new InventoryItem(
                Kind.HOOK, event, file.scope(), file.name(), Status.ACTIVE, values, null);
    }

    static String host(String url) {
        try {
            var host = java.net.URI.create(url).getHost();
            return host == null ? "endereço não reconhecido" : host;
        } catch (IllegalArgumentException e) {
            return "endereço não reconhecido";
        }
    }

    private static InventoryItem item(SettingsFile file, String name, List<String> values) {
        return new InventoryItem(
                Kind.SETTING, name, file.scope(), file.name(), Status.ACTIVE, values, null);
    }

    private static List<String> describe(String name, JsonNode value) {
        if (Redactor.isSensitiveName(name) && !value.isBoolean() && !value.isNumber()) {
            return List.of(Redactor.HIDDEN);
        }
        if (value.isArray()) {
            return value.valueStream().map(SettingsReader::describeInline).toList();
        }
        if (value.isObject()) {
            return value.propertyStream()
                    .map(field ->
                            field.getKey()
                                    + ": "
                                    + (name.equals("env") || name.equals("headers")
                                            ? Redactor.HIDDEN
                                            : String.join(
                                                    ", ",
                                                    describe(field.getKey(), field.getValue()))))
                    .toList();
        }
        return List.of(describeInline(value));
    }

    private static String describeInline(JsonNode value) {
        if (value.isObject()) {
            return String.join("; ", describe("", value));
        }
        return Redactor.redact(value.isString() ? value.asString() : value.toString());
    }

    private static Optional<SettingsFile> winner(List<SettingsFile> files, String key) {
        return files.stream()
                .filter(file -> file.content().has(key))
                .min(
                        java.util.Comparator.comparingInt(
                                file -> Precedence.SETTINGS.indexOf(file.scope())));
    }

    private static boolean isTrue(JsonNode node) {
        return node != null && node.isBoolean() && node.asBoolean();
    }

    private static List<Map.Entry<String, JsonNode>> properties(JsonNode node) {
        return node == null || !node.isObject() ? List.of() : List.copyOf(node.properties());
    }
}
