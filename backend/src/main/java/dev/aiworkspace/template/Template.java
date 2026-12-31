package dev.aiworkspace.template;

import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.JsonText;
import dev.aiworkspace.template.EnvironmentItem.Kind;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Ambiente reutilizável e o seu formato de arquivo. */
record Template(String name, String description, List<EnvironmentItem> items) {

    static final int MAX_BYTES = 4 * 1024 * 1024;

    private static final String FORMAT = "ai-workspace-template";
    private static final int VERSION = 1;
    private static final int MAX_ITEMS = 500;

    private static final JsonMapper JSON =
            JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    Template {
        name = name == null ? "" : name.strip();
        description = description == null ? "" : description.strip();
        items = List.copyOf(items);
        if (name.isEmpty() || name.length() > 80 || description.length() > 500) {
            throw ApiException.rejected(
                    "INVALID_TEMPLATE",
                    "O nome precisa ter de 1 a 80 caracteres, e a descrição, até 500.");
        }
        if (items.size() > MAX_ITEMS) {
            throw ApiException.rejected(
                    "INVALID_TEMPLATE", "O template passa de " + MAX_ITEMS + " itens.");
        }
        var seen = new HashSet<String>();
        for (var item : items) {
            // No Windows, "a.md" e "A.md" são o mesmo arquivo.
            var id =
                    item.kind().isFile()
                            ? Normalizer.normalize(item.id(), Normalizer.Form.NFC)
                                    .toLowerCase(Locale.ROOT)
                            : item.id();
            if (!seen.add(id)) {
                throw ApiException.rejected("INVALID_TEMPLATE", "Item repetido: " + item.key());
            }
        }
    }

    /** O item de mesma identidade é trocado no lugar. */
    Template with(List<EnvironmentItem> added) {
        var ids = added.stream().map(EnvironmentItem::id).collect(Collectors.toSet());
        var result = new ArrayList<>(without(ids).items());
        result.addAll(added);
        return new Template(name, description, result);
    }

    Template without(Set<String> ids) {
        return new Template(
                name,
                description,
                items.stream().filter(item -> !ids.contains(item.id())).toList());
    }

    String write() {
        var root = JSON.createObjectNode();
        root.put("format", FORMAT);
        root.put("version", VERSION);
        root.put("name", name);
        root.put("description", description);
        var list = root.putArray("items");
        for (var item : items) {
            var node = list.addObject();
            node.put("kind", item.kind().name());
            node.put("key", item.key());
            node.set("content", item.content());
        }
        var text = JSON.writeValueAsString(root) + "\n";
        if (text.length() > MAX_BYTES) {
            throw ApiException.rejected("TOO_LARGE", "O template passa do limite de 4 MB.");
        }
        return text;
    }

    /** Só confere a estrutura; o conteúdo de cada item é conferido por {@link ItemCodec}. */
    static Template read(String text) {
        var root = JsonText.parse(text).root();
        if (!root.path("format").asString("").equals(FORMAT)) {
            throw ApiException.rejected(
                    "INVALID_TEMPLATE", "O arquivo não é um template do AI Workspace.");
        }
        if (!root.path("version").isInt() || root.path("version").asInt() != VERSION) {
            throw ApiException.rejected(
                    "INVALID_TEMPLATE", "O template foi feito por outra versão do aplicativo.");
        }
        if (!root.path("items").isArray()) {
            throw ApiException.rejected("INVALID_TEMPLATE", "O template não tem lista de itens.");
        }
        return new Template(
                root.path("name").asString(""),
                root.path("description").asString(""),
                root.path("items").valueStream().map(Template::item).toList());
    }

    private static EnvironmentItem item(JsonNode node) {
        var kind = node.path("kind").asString("");
        var content = node.path("content");
        var key = node.path("key").asString("");
        for (var known : Kind.values()) {
            if (known.name().equals(kind) && !key.isBlank() && !content.isMissingNode()) {
                return new EnvironmentItem(known, key, content);
            }
        }
        throw ApiException.rejected(
                "INVALID_TEMPLATE", "O template tem um item que este aplicativo não reconhece.");
    }
}
