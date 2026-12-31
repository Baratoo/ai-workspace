package dev.aiworkspace.config;

import dev.aiworkspace.change.ChangeService;
import dev.aiworkspace.change.ChangeService.Preview;
import dev.aiworkspace.change.Draft;
import dev.aiworkspace.change.FileChange;
import dev.aiworkspace.change.OperationHistory;
import dev.aiworkspace.change.OperationHistory.Version;
import dev.aiworkspace.claude.InventoryItem;
import dev.aiworkspace.claude.InventoryService;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.claude.SettingsKeys;
import dev.aiworkspace.claude.SettingsKeys.Kind;
import dev.aiworkspace.claude.SettingsKeys.Rule;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Hashes;
import dev.aiworkspace.shared.JsonText;
import dev.aiworkspace.shared.Redactor;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;

/** Ajustes e permissões, um por vez, só com chaves da referência oficial. */
@Service
public class SettingsService {

    private static final JsonMapper JSON = JsonMapper.shared();

    /** Do menos para o mais permissivo, para saber quando uma troca amplia. */
    private static final List<String> MODES =
            List.of(
                    "plan",
                    "dontAsk",
                    "default",
                    "manual",
                    "acceptEdits",
                    "auto",
                    "bypassPermissions");

    /** Ligar estes itens dispensa uma confirmação ou uma proteção. */
    private static final Set<String> WIDEN_WHEN_TRUE =
            Set.of(
                    "enableAllProjectMcpServers",
                    "skipDangerousModePermissionPrompt",
                    "skipAutoPermissionPrompt",
                    "sandbox.autoAllowBashIfSandboxed",
                    "sandbox.allowUnsandboxedCommands",
                    "sandbox.filesystem.disabled");

    private static final Set<String> WIDEN_WHEN_NOT_TRUE =
            Set.of(
                    "sandbox.enabled",
                    "sandbox.failIfUnavailable",
                    "permissions.blockReadsOutsideWorkingDirectories",
                    "permissions.blockWritesOutsideWorkingDirectories",
                    "permissions.denyInsteadOfPrompting",
                    "disableAutoMode",
                    "permissions.disableBypassPermissionsMode",
                    "disableSkillShellExecution");

    private static final Set<String> WIDEN_WHEN_GROWS =
            Set.of(
                    "permissions.allow",
                    "permissions.additionalDirectories",
                    "enabledMcpjsonServers",
                    "sandbox.excludedCommands",
                    "sandbox.filesystem.allowWrite",
                    "sandbox.filesystem.allowRead",
                    "sandbox.network.allowedDomains",
                    "sandbox.network.allowUnixSockets");

    private static final Set<String> WIDEN_WHEN_SHRINKS =
            Set.of(
                    "permissions.ask",
                    "permissions.deny",
                    "disabledMcpjsonServers",
                    "sandbox.filesystem.denyRead",
                    "sandbox.filesystem.denyWrite",
                    "sandbox.network.deniedDomains");

    private final ConfigFiles files;
    private final ChangeService changes;
    private final InventoryService inventory;
    private final SettingsKeys keys;
    private final OperationHistory history;

    SettingsService(
            ConfigFiles files,
            ChangeService changes,
            InventoryService inventory,
            SettingsKeys keys,
            OperationHistory history) {
        this.files = files;
        this.changes = changes;
        this.inventory = inventory;
        this.keys = keys;
        this.history = history;
    }

    static List<ConfigTarget> targets(String projectId, boolean personal) {
        var targets = new ArrayList<ConfigTarget>();
        targets.add(new ConfigTarget(Scope.LOCAL, projectId));
        targets.add(new ConfigTarget(Scope.PROJECT, projectId));
        if (personal) {
            targets.add(new ConfigTarget(Scope.USER, null));
        }
        return targets;
    }

    record SettingsFile(
            ConfigTarget target, String label, boolean exists, String hash, String problem) {}

    /**
     * Regra de permissão em um arquivo.
     *
     * @param text com credenciais ocultas
     * @param fingerprint identifica a regra original na hora de remover
     * @param shadowedBy regra que vence esta, quando dá para afirmar
     */
    record PermissionRule(
            Scope scope, String list, String text, String fingerprint, String shadowedBy) {}

    /**
     * @param scopes onde a chave vale; @param options valores aceitos, se forem fixos
     */
    record Key(String name, List<Scope> scopes, String type, List<String> options) {}

    record Settings(
            List<SettingsFile> files,
            List<InventoryItem> items,
            List<PermissionRule> permissions,
            List<Key> keys) {}

    Settings read(String projectId) {
        var all = inventory.read(projectId);
        var opened = new ArrayList<SettingsFile>();
        var rules = new ArrayList<PermissionRule>();
        for (var target : targets(projectId, all.personalIncluded())) {
            var file = files.settings(target);
            opened.add(
                    new SettingsFile(
                            target,
                            target.settingsLabel(),
                            file.exists(),
                            file.hash(),
                            file.problem()));
            if (file.json() != null) {
                collectRules(target.scope(), file.json().root(), rules);
            }
        }
        return new Settings(
                opened,
                all.items().stream()
                        .filter(item -> item.kind() == InventoryItem.Kind.SETTING)
                        .filter(item ->
                                !item.name().matches("permissions\\.(allow|ask|deny)")
                                        || item.scope() == Scope.MANAGED)
                        .toList(),
                withShadows(rules),
                keys.all().entrySet().stream()
                        .filter(key -> editable(key.getKey(), key.getValue()))
                        .map(key ->
                                new Key(
                                        key.getKey(),
                                        key.getValue().scopes().stream()
                                                .filter(scope -> scope != Scope.MANAGED)
                                                .toList(),
                                        key.getValue().type(),
                                        key.getValue().options()))
                        .sorted(java.util.Comparator.comparing(Key::name))
                        .toList());
    }

    /** Hooks têm tela própria; objetos com chaves conhecidas são editados por elas. */
    private boolean editable(String name, Rule rule) {
        return !name.equals("hooks")
                && !keys.hasChildren(name)
                && rule.scopes().stream().anyMatch(scope -> scope != Scope.MANAGED);
    }

    private static void collectRules(Scope scope, JsonNode root, List<PermissionRule> rules) {
        for (var list : List.of("deny", "ask", "allow")) {
            for (var rule : root.path("permissions").path(list)) {
                if (rule.isString()) {
                    rules.add(
                            new PermissionRule(
                                    scope,
                                    list,
                                    Redactor.redact(rule.asString()),
                                    print(rule.asString()),
                                    null));
                }
            }
        }
    }

    /**
     * Negar vence perguntar, que vence permitir, em qualquer escopo. Só afirma o que é certo: regra
     * idêntica, ou regra que cobre a ferramenta inteira.
     */
    private static List<PermissionRule> withShadows(List<PermissionRule> rules) {
        var order = List.of("deny", "ask", "allow");
        return rules.stream()
                .map(rule ->
                        rules.stream()
                                .filter(other ->
                                        order.indexOf(other.list()) < order.indexOf(rule.list()))
                                .filter(other ->
                                        other.fingerprint().equals(rule.fingerprint())
                                                || (!other.text().contains("(")
                                                        && rule.text()
                                                                .startsWith(other.text() + "(")))
                                .findFirst()
                                .map(other ->
                                        new PermissionRule(
                                                rule.scope(),
                                                rule.list(),
                                                rule.text(),
                                                rule.fingerprint(),
                                                other.list() + ": " + other.text()))
                                .orElse(rule))
                .toList();
    }

    /** Define ou remove ({@code value} nulo) uma chave. Em listas, use {@link #planListChange}. */
    Preview planSet(ConfigTarget target, String key, Object value, String baseHash) {
        var file = files.settings(target);
        ConfigFiles.requireSame(file, baseHash);
        var json = file.require();
        var rule = requireRule(target, key);
        var path = path(key, rule);
        var before = at(json.root(), path);
        JsonNode node = value == null ? null : JSON.valueToTree(value);
        if (node != null) {
            requireType(key, rule, node);
            if (rule.type().equals("LIST")) {
                throw ApiException.rejected("INVALID_VALUE", "Altere a lista item a item.");
            }
            // Texto mascarado que voltasse apagaria o valor real.
            if (node.toString().contains(Redactor.HIDDEN)) {
                throw ApiException.rejected(
                        "INVALID_VALUE",
                        "Este valor tem partes ocultas. Edite-o direto no arquivo.");
            }
        }
        return plan(
                target,
                file,
                key,
                before,
                node,
                node == null ? json.remove(path) : json.set(path, node));
    }

    /** Acrescenta um item, ou remove o da impressão digital ou da posição dada. */
    Preview planListChange(
            ConfigTarget target,
            String key,
            String add,
            String removeFingerprint,
            Integer removeAt,
            String baseHash) {
        var file = files.settings(target);
        ConfigFiles.requireSame(file, baseHash);
        var json = file.require();
        var rule = requireRule(target, key);
        if (rule.kind() != Kind.LIST || !rule.type().equals("LIST")) {
            throw ApiException.rejected("INVALID_VALUE", key + " não é uma lista de textos.");
        }
        var path = path(key, rule);
        var before = at(json.root(), path);
        var after = before == null ? JSON.createArrayNode() : (ArrayNode) before.deepCopy();
        if (removeFingerprint != null) {
            var index = 0;
            while (index < after.size()
                    && !print(after.get(index).asString("")).equals(removeFingerprint)) {
                index++;
            }
            if (index == after.size()) {
                throw dev.aiworkspace.workspace.SafeWriter.changedOutside();
            }
            after.remove(index);
        }
        if (removeAt != null) {
            // A posição é a da tela; o hash do arquivo garante que nada mudou desde então.
            if (removeAt < 0 || removeAt >= after.size()) {
                throw dev.aiworkspace.workspace.SafeWriter.changedOutside();
            }
            after.remove(removeAt.intValue());
        }
        if (add != null) {
            var text = add.strip();
            if (text.isEmpty() || text.length() > 2_000) {
                throw ApiException.rejected("INVALID_VALUE", "Escreva o item da lista.");
            }
            if (key.startsWith("permissions.") && !key.endsWith("Directories")) {
                requirePermission(text);
            }
            if (after.valueStream().anyMatch(item -> item.asString("").equals(text))) {
                throw ApiException.rejected("NO_CHANGES", "Este item já está na lista.");
            }
            after.add(text);
        }
        return plan(
                target,
                file,
                key,
                before,
                after,
                after.isEmpty() ? json.remove(path) : json.set(path, after));
    }

    private Preview plan(
            ConfigTarget target,
            ConfigFiles.ConfigFile file,
            String key,
            JsonNode before,
            JsonNode after,
            JsonText result) {
        var warnings = new ArrayList<String>();
        if (target.scope() == Scope.PROJECT
                && (key.startsWith("env.") || Redactor.isSensitiveName(key))) {
            warnings.add(
                    "Este arquivo costuma ir para o Git. Para um valor secreto, use o arquivo local.");
        }
        if (key.equals("permissions.defaultMode")
                && target.scope() != Scope.USER
                && after != null
                && List.of("auto", "bypassPermissions").contains(after.asString(""))) {
            warnings.add(
                    "O Claude Code só aceita este modo na configuração pessoal; aqui será ignorado.");
        }
        return changes.plan(
                Draft.of(
                                key.startsWith("permissions.")
                                        ? "permission.update"
                                        : "setting.update",
                                target.projectId(),
                                (after == null ? "Remover ajuste " : "Alterar ajuste ") + key,
                                List.of(files.change(target, file, result)))
                        .warn(warnings)
                        .widening(widens(key, before, after)));
    }

    // Versões do arquivo
    // ---------------------------------------------------------------------------

    List<Version> versions(ConfigTarget target) {
        return history.versions(files.settings(target).root(), target.settingsPath());
    }

    Preview planRestore(ConfigTarget target, String operationId) {
        var file = files.settings(target);
        var now = new java.util.LinkedHashMap<String, byte[]>();
        if (file.content() != null) {
            now.put(file.path(), file.content());
        }
        var then = history.before(file.root(), file.path(), operationId, now).get(file.path());
        return changes.plan(
                Draft.of(
                                "setting.restore",
                                target.projectId(),
                                "Restaurar " + target.settingsLabel(),
                                List.of(
                                        new FileChange(
                                                file.root(), file.path(), file.content(), then)))
                        .widening(widens(parse(file.content()), parse(then))));
    }

    private static JsonNode parse(byte[] content) {
        try {
            return content == null
                    ? JSON.createObjectNode()
                    : JsonText.parse(dev.aiworkspace.shared.TextDocument.decode(content).text())
                            .root();
        } catch (ApiException e) {
            return JSON.createObjectNode();
        }
    }

    // Permissões
    // -----------------------------------------------------------------------------------

    /** Compara dois arquivos inteiros. Serve a quem troca vários ajustes de uma vez. */
    public static boolean widens(JsonNode before, JsonNode after) {
        var names = new ArrayList<String>(List.of("permissions.defaultMode"));
        names.addAll(WIDEN_WHEN_TRUE);
        names.addAll(WIDEN_WHEN_NOT_TRUE);
        names.addAll(WIDEN_WHEN_GROWS);
        names.addAll(WIDEN_WHEN_SHRINKS);
        return names.stream()
                .anyMatch(name -> {
                    var path = List.of(name.split("\\."));
                    return widens(name, at(before, path), at(after, path));
                });
    }

    static boolean widens(String key, JsonNode before, JsonNode after) {
        if (Objects.equals(before, after)) {
            return false;
        }
        if (key.equals("permissions.defaultMode")) {
            return level(after) > level(before);
        }
        if (WIDEN_WHEN_TRUE.contains(key)) {
            return isTrue(after);
        }
        if (WIDEN_WHEN_NOT_TRUE.contains(key)) {
            return before != null && !before.equals(after) && !isFalse(before);
        }
        if (WIDEN_WHEN_GROWS.contains(key)) {
            return !texts(before).containsAll(texts(after));
        }
        return WIDEN_WHEN_SHRINKS.contains(key) && !texts(after).containsAll(texts(before));
    }

    private static int level(JsonNode mode) {
        return modeLevel(mode == null ? null : mode.asString(""));
    }

    /** Quanto maior, menos confirmações. Ausente ou desconhecido vale como o padrão. */
    public static int modeLevel(String mode) {
        var index = mode == null ? -1 : MODES.indexOf(mode);
        return index < 0 ? MODES.indexOf("default") : index;
    }

    private static boolean isTrue(JsonNode node) {
        return node != null && node.isBoolean() && node.asBoolean();
    }

    private static boolean isFalse(JsonNode node) {
        return node.isBoolean() && !node.asBoolean();
    }

    private static List<String> texts(JsonNode node) {
        return node == null || !node.isArray()
                ? List.of()
                : node.valueStream().map(item -> item.asString("")).toList();
    }

    /** {@code Ferramenta} ou {@code Ferramenta(detalhe)}, a forma documentada das regras. */
    static void requirePermission(String text) {
        if (!text.matches("[A-Za-z_*][\\w*.:-]*(\\(.+\\))?")) {
            throw ApiException.rejected(
                    "INVALID_VALUE",
                    "Use Ferramenta ou Ferramenta(detalhe), como Bash(git status *) ou Read(src/**).");
        }
    }

    // Chaves
    // ---------------------------------------------------------------------------------------

    private Rule requireRule(ConfigTarget target, String key) {
        var rule = keys.find(key);
        if (rule == null) {
            var dot = key.indexOf('.');
            var parent = dot < 0 ? null : keys.find(key.substring(0, dot));
            rule = parent != null && parent.kind() == Kind.MAP ? parent : null;
        }
        if (rule == null || !editable(key, rule)) {
            throw ApiException.rejected(
                    "UNKNOWN_KEY",
                    "Esta chave não está na referência oficial ou não é editada aqui.");
        }
        if (!rule.accepts(target.scope())) {
            throw ApiException.rejected("INVALID_SCOPE", rule.acceptedScopes());
        }
        return rule;
    }

    /** Em mapas, só o primeiro ponto separa: {@code env.A.B} é a variável "A.B". */
    private List<String> path(String key, Rule rule) {
        if (rule.kind() == Kind.MAP && keys.find(key) == null) {
            var dot = key.indexOf('.');
            return List.of(key.substring(0, dot), key.substring(dot + 1));
        }
        return List.of(key.split("\\."));
    }

    List<String> path(String key) {
        var rule = keys.find(key);
        return path(key, rule == null ? keys.find(key.substring(0, key.indexOf('.'))) : rule);
    }

    void requireSetting(ConfigTarget target, String key, JsonNode value) {
        requireType(key, requireRule(target, key), value);
    }

    private static void requireType(String key, Rule rule, JsonNode value) {
        var valid =
                rule.kind() == Kind.MAP && key.contains(".")
                        ? value.isString() || value.isBoolean() || value.isNumber()
                        : switch (rule.type()) {
                            case "BOOLEAN" -> value.isBoolean();
                            case "NUMBER" -> value.isNumber();
                            case "STRING" -> value.isString();
                            case "ENUM" -> rule.options().contains(value.asString(""));
                            case "LIST" ->
                                    value.isArray()
                                            && value.valueStream().allMatch(JsonNode::isString);
                            default -> value.isObject() || value.isArray() || value.isBoolean();
                        };
        if (!valid) {
            throw ApiException.rejected(
                    "INVALID_VALUE", "O valor não é do tipo que " + key + " aceita.");
        }
    }

    static JsonNode at(JsonNode root, List<String> path) {
        var node = root;
        for (var name : path) {
            node = node.path(name);
        }
        return node.isMissingNode() ? null : node;
    }

    private static String print(String text) {
        return Hashes.sha256(text.getBytes(StandardCharsets.UTF_8));
    }
}
