package dev.aiworkspace.claude;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Chaves conhecidas de settings.json, extraídas da referência oficial. */
@Component
public class SettingsKeys {

    public enum Kind {
        VALUE,
        LIST,
        MAP,
        SPECIAL
    }

    /** Escopos vazios: a chave pertence a {@code ~/.claude.json}, não a settings.json. */
    /**
     * @param type BOOLEAN, NUMBER, STRING, ENUM, LIST (de textos) ou JSON
     */
    public record Rule(Set<Scope> scopes, Kind kind, String type, List<String> options) {

        public boolean accepts(Scope scope) {
            return scopes.contains(scope);
        }

        public String acceptedScopes() {
            return scopes.isEmpty()
                    ? "Esta chave não vale em settings.json, só em ~/.claude.json."
                    : "Só vale em: "
                            + scopes.stream()
                                    .map(Precedence::label)
                                    .collect(Collectors.joining(", "))
                            + ".";
        }
    }

    private final Map<String, Rule> rules = new HashMap<>();

    SettingsKeys() {
        try (var stream = new ClassPathResource("claude/settings-keys.tsv").getInputStream()) {
            new String(stream.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.startsWith("#"))
                    .map(line -> line.split("\t"))
                    .forEach(cells -> rules.put(cells[0], rule(cells)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Rule find(String key) {
        return rules.get(key);
    }

    public Map<String, Rule> all() {
        return Map.copyOf(rules);
    }

    public boolean hasChildren(String key) {
        return rules.keySet().stream().anyMatch(name -> name.startsWith(key + "."));
    }

    private static Rule rule(String[] cells) {
        var type = cells[3].split(":", 2);
        return new Rule(
                scopes(cells[1]),
                Kind.valueOf(cells[2]),
                type[0],
                type.length == 1 ? List.of() : List.of(type[1].split(",")));
    }

    private static Set<Scope> scopes(String text) {
        return switch (text) {
            case "ANY" -> EnumSet.allOf(Scope.class);
            case "GLOBAL" -> Set.of();
            default -> {
                var scopes = EnumSet.noneOf(Scope.class);
                for (var name : text.split(",")) {
                    scopes.add(Scope.valueOf(name));
                }
                yield scopes;
            }
        };
    }
}
