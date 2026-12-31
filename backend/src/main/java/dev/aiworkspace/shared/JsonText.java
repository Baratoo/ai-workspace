package dev.aiworkspace.shared;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Edita um arquivo JSON mexendo só no trecho pedido: ordem, espaços e propriedades desconhecidas do
 * resto continuam como o usuário deixou.
 */
public final class JsonText {

    private static final JsonMapper STRICT =
            JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

    private final String text;
    private final JsonNode root;
    private final String unit;

    private JsonText(String text, JsonNode root) {
        this.text = text;
        this.root = root;
        this.unit = indentation(text);
    }

    /** Texto vazio vale como um objeto vazio. */
    public static JsonText parse(String text) {
        if (text.isBlank()) {
            return new JsonText("{}\n", STRICT.createObjectNode());
        }
        try {
            var root = STRICT.readTree(text);
            if (!root.isObject()) {
                throw invalid("O conteúdo não é um objeto JSON.");
            }
            return new JsonText(text, root);
        } catch (JacksonException e) {
            var location = e.getLocation();
            throw invalid(
                    location == null || location.getLineNr() < 1
                            ? "O arquivo tem JSON inválido ou chaves repetidas."
                            : "O arquivo tem JSON inválido ou chave repetida na linha "
                                    + location.getLineNr()
                                    + ".");
        }
    }

    public JsonNode root() {
        return root;
    }

    public String text() {
        return text;
    }

    /** Define o valor, criando os objetos que faltarem no caminho. */
    public JsonText set(List<String> path, JsonNode value) {
        var position = skipSpace(0);
        for (var depth = 0; ; depth++) {
            var object = scanObject(position);
            var name = path.get(depth);
            var member = object.find(name);
            if (member == null) {
                var created = value;
                for (var index = path.size() - 1; index > depth; index--) {
                    created = STRICT.createObjectNode().set(path.get(index), created);
                }
                return insert(object, depth, name, created);
            }
            if (depth == path.size() - 1) {
                return replace(member.valueStart(), member.valueEnd(), render(value, depth + 1));
            }
            if (text.charAt(member.valueStart()) != '{') {
                throw invalid("A chave " + name + " não é um objeto.");
            }
            position = member.valueStart();
        }
    }

    /** Sem efeito se o caminho não existir. */
    public JsonText remove(List<String> path) {
        var position = skipSpace(0);
        for (var depth = 0; depth < path.size(); depth++) {
            if (text.charAt(position) != '{') {
                return this;
            }
            var object = scanObject(position);
            var index = object.indexOf(path.get(depth));
            if (index < 0) {
                return this;
            }
            var member = object.members().get(index);
            if (depth < path.size() - 1) {
                position = member.valueStart();
                continue;
            }
            var members = object.members();
            if (members.size() == 1) {
                return replace(object.start() + 1, object.end() - 1, "");
            }
            return index == members.size() - 1
                    ? replace(members.get(index - 1).valueEnd(), member.valueEnd(), "")
                    : replace(member.keyStart(), members.get(index + 1).keyStart(), "");
        }
        return this;
    }

    /** Troca por {@code •••} os textos que {@code secret} apontar pelo nome do pai e da chave. */
    public String mask(
            BiPredicate<String, String> secret, java.util.function.UnaryOperator<String> other) {
        var result = new StringBuilder(text);
        var spans = new ArrayList<Map.Entry<int[], String>>();
        collect(skipSpace(0), "", "", false, secret, other, spans);
        for (var index = spans.size() - 1; index >= 0; index--) {
            var span = spans.get(index);
            result.replace(span.getKey()[0], span.getKey()[1], span.getValue());
        }
        return result.toString();
    }

    private int collect(
            int start,
            String parent,
            String key,
            boolean hidden,
            BiPredicate<String, String> secret,
            java.util.function.UnaryOperator<String> other,
            List<Map.Entry<int[], String>> spans) {
        var hide = hidden || secret.test(parent, key);
        switch (text.charAt(start)) {
            case '{' -> {
                var object = scanObject(start);
                for (var member : object.members()) {
                    collect(member.valueStart(), key, member.key(), hide, secret, other, spans);
                }
                return object.end();
            }
            case '[' -> {
                var position = skipSpace(start + 1);
                while (text.charAt(position) != ']') {
                    position =
                            skipSpace(collect(position, parent, key, hide, secret, other, spans));
                    if (text.charAt(position) == ',') {
                        position = skipSpace(position + 1);
                    }
                }
                return position + 1;
            }
            case '"' -> {
                var end = scanString(start);
                var value = STRICT.readTree(text.substring(start, end)).asString();
                var shown = hide ? "•••" : other.apply(value);
                if (!shown.equals(value)) {
                    spans.add(Map.entry(new int[] {start, end}, STRICT.writeValueAsString(shown)));
                }
                return end;
            }
            default -> {
                return scanValue(start);
            }
        }
    }

    private JsonText insert(ObjectSpan object, int depth, String name, JsonNode value) {
        var entry = STRICT.writeValueAsString(name) + ": " + render(value, depth + 1);
        var line = "\n" + unit.repeat(depth + 1);
        if (object.members().isEmpty()) {
            return replace(
                    object.start() + 1, object.end() - 1, line + entry + "\n" + unit.repeat(depth));
        }
        var first = object.members().getFirst().keyStart();
        var inline = text.substring(object.start(), first).indexOf('\n') < 0;
        var end = object.members().getLast().valueEnd();
        return replace(end, end, "," + (inline ? " " : line) + entry);
    }

    private JsonText replace(int start, int end, String replacement) {
        return parse(text.substring(0, start) + replacement + text.substring(end));
    }

    private String render(JsonNode value, int depth) {
        var line = "\n" + unit.repeat(depth + 1);
        var end = "\n" + unit.repeat(depth);
        if (value.isObject() && !value.isEmpty()) {
            var parts = new ArrayList<String>();
            value.properties()
                    .forEach(field ->
                            parts.add(
                                    STRICT.writeValueAsString(field.getKey())
                                            + ": "
                                            + render(field.getValue(), depth + 1)));
            return "{" + line + String.join("," + line, parts) + end + "}";
        }
        if (value.isArray() && !value.isEmpty()) {
            var parts = new ArrayList<String>();
            value.forEach(item -> parts.add(render(item, depth + 1)));
            return "[" + line + String.join("," + line, parts) + end + "]";
        }
        return STRICT.writeValueAsString(value);
    }

    // Varredura. O texto já foi validado pelo Jackson, então só é preciso achar os limites.

    private record Member(int keyStart, String key, int valueStart, int valueEnd) {}

    private record ObjectSpan(int start, int end, List<Member> members) {
        Member find(String key) {
            var index = indexOf(key);
            return index < 0 ? null : members.get(index);
        }

        int indexOf(String key) {
            for (var index = 0; index < members.size(); index++) {
                if (members.get(index).key().equals(key)) {
                    return index;
                }
            }
            return -1;
        }
    }

    private ObjectSpan scanObject(int start) {
        var members = new ArrayList<Member>();
        var position = skipSpace(start + 1);
        while (text.charAt(position) != '}') {
            var keyStart = position;
            position = scanString(position);
            var key = STRICT.readTree(text.substring(keyStart, position)).asString();
            var valueStart = skipSpace(skipSpace(position) + 1);
            var valueEnd = scanValue(valueStart);
            members.add(new Member(keyStart, key, valueStart, valueEnd));
            position = skipSpace(valueEnd);
            if (text.charAt(position) == ',') {
                position = skipSpace(position + 1);
            }
        }
        return new ObjectSpan(start, position + 1, members);
    }

    private int scanValue(int start) {
        var first = text.charAt(start);
        if (first == '"') {
            return scanString(start);
        }
        if (first != '{' && first != '[') {
            var position = start;
            while (position < text.length() && ",]} \t\r\n".indexOf(text.charAt(position)) < 0) {
                position++;
            }
            return position;
        }
        var depth = 0;
        for (var position = start; ; position++) {
            switch (text.charAt(position)) {
                case '"' -> position = scanString(position) - 1;
                case '{', '[' -> depth++;
                case '}', ']' -> {
                    if (--depth == 0) {
                        return position + 1;
                    }
                }
                default -> {}
            }
        }
    }

    private int scanString(int start) {
        for (var position = start + 1; ; position++) {
            if (text.charAt(position) == '\\') {
                position++;
            } else if (text.charAt(position) == '"') {
                return position + 1;
            }
        }
    }

    private int skipSpace(int position) {
        while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
            position++;
        }
        return position;
    }

    private static String indentation(String text) {
        var open = text.indexOf('{');
        var line = text.indexOf('\n', open);
        if (line < 0) {
            return "  ";
        }
        var end = line + 1;
        while (end < text.length() && (text.charAt(end) == ' ' || text.charAt(end) == '\t')) {
            end++;
        }
        return end == line + 1 ? "  " : text.substring(line + 1, end);
    }

    private static ApiException invalid(String detail) {
        return ApiException.rejected("INVALID_JSON", detail);
    }
}
