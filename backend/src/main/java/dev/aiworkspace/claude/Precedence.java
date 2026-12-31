package dev.aiworkspace.claude;

import static dev.aiworkspace.claude.Scope.LOCAL;
import static dev.aiworkspace.claude.Scope.MANAGED;
import static dev.aiworkspace.claude.Scope.PROJECT;
import static dev.aiworkspace.claude.Scope.USER;

import dev.aiworkspace.claude.InventoryItem.Status;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Regras oficiais de quem vence quando o mesmo nome aparece em mais de um escopo.
 *
 * <p>Não existe uma ordem única: em Skills o pessoal vence o projeto; em subagents é o contrário.
 */
final class Precedence {

    static final List<Scope> SETTINGS = List.of(MANAGED, LOCAL, PROJECT, USER);
    static final List<Scope> SKILLS = List.of(MANAGED, USER, PROJECT);
    static final List<Scope> AGENTS = List.of(MANAGED, PROJECT, USER);
    static final List<Scope> MCP = List.of(LOCAL, PROJECT, USER);

    private Precedence() {}

    /** O nome vale uma vez, na versão do primeiro escopo de {@code order}. */
    static List<InventoryItem> winnerPerName(List<InventoryItem> items, List<Scope> order) {
        var result = new ArrayList<InventoryItem>();
        for (var group : grouped(items, name -> name.toLowerCase(Locale.ROOT))) {
            var best = group.stream().mapToInt(item -> order.indexOf(item.scope())).min();
            var winners =
                    group.stream()
                            .filter(item -> order.indexOf(item.scope()) == best.orElseThrow())
                            .toList();
            for (var item : group) {
                if (!winners.contains(item)) {
                    result.add(
                            item.with(
                                    Status.OVERRIDDEN,
                                    "Substituído por: " + label(winners.getFirst().scope())));
                } else if (winners.size() > 1) {
                    result.add(
                            item.with(
                                    Status.UNVERIFIED,
                                    "Nome repetido no mesmo escopo; só um deles vale."));
                } else {
                    result.add(item.with(Status.ACTIVE, item.note()));
                }
            }
        }
        return result;
    }

    /** Todos valem ao mesmo tempo. */
    static List<InventoryItem> combined(List<InventoryItem> items) {
        var status = items.size() > 1 ? Status.COMBINED : Status.ACTIVE;
        return items.stream().map(item -> item.with(status, item.note())).toList();
    }

    static List<InventoryItem> settings(
            List<InventoryItem> items, Function<String, SettingsKeys.Rule> rules) {
        var result = new ArrayList<InventoryItem>();
        for (var group : grouped(items, Function.identity())) {
            var rule = rules.apply(group.getFirst().name());
            if (rule == null) {
                group.forEach(item ->
                        result.add(
                                item.with(
                                        Status.UNVERIFIED,
                                        "Chave que este aplicativo não reconhece.")));
                continue;
            }
            var accepted = new ArrayList<InventoryItem>();
            for (var item : group) {
                if (rule.accepts(item.scope())) {
                    accepted.add(item);
                } else {
                    result.add(item.with(Status.IGNORED, rule.acceptedScopes()));
                }
            }
            result.addAll(resolve(accepted, rule));
        }
        return result;
    }

    private static List<InventoryItem> resolve(List<InventoryItem> items, SettingsKeys.Rule rule) {
        if (items.size() < 2 && rule.kind() != SettingsKeys.Kind.MAP) {
            return combined(items);
        }
        return switch (rule.kind()) {
            case VALUE -> winnerPerName(items, SETTINGS);
            case LIST -> combined(items);
            case SPECIAL -> unverified(items, "Esta chave tem uma regra própria na documentação.");
            case MAP -> items; // decidido pelo objeto inteiro, em SettingsReader
        };
    }

    static List<InventoryItem> unverified(List<InventoryItem> items, String note) {
        return items.stream().map(item -> item.with(Status.UNVERIFIED, note)).toList();
    }

    static String label(Scope scope) {
        return switch (scope) {
            case MANAGED -> "organização";
            case LOCAL -> "projeto (local)";
            case PROJECT -> "projeto";
            case USER -> "pessoal";
        };
    }

    private static Collection<List<InventoryItem>> grouped(
            List<InventoryItem> items, Function<String, String> key) {
        var groups = new LinkedHashMap<String, List<InventoryItem>>();
        for (var item : items) {
            groups.computeIfAbsent(key.apply(item.name()), ignored -> new ArrayList<>()).add(item);
        }
        return groups.values();
    }
}
