package dev.aiworkspace.config;

import dev.aiworkspace.change.ChangeService;
import dev.aiworkspace.change.ChangeService.Preview;
import dev.aiworkspace.change.Draft;
import dev.aiworkspace.change.FileChange;
import dev.aiworkspace.claude.InventoryItem;
import dev.aiworkspace.claude.InventoryService;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Hashes;
import dev.aiworkspace.shared.JsonText;
import dev.aiworkspace.shared.Redactor;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Hooks dos arquivos settings.json. Nenhum é executado, em nenhum momento. */
@Service
class HookService {

    private static final JsonMapper JSON = JsonMapper.shared();

    /** Eventos documentados em code.claude.com/docs/en/hooks, em 31/12/2026. */
    static final List<String> EVENTS =
            List.of(
                    "SessionStart",
                    "Setup",
                    "UserPromptSubmit",
                    "UserPromptExpansion",
                    "PreSkillShellCommand",
                    "PreToolUse",
                    "PermissionRequest",
                    "PermissionDenied",
                    "PostToolUse",
                    "PostToolUseFailure",
                    "PostToolBatch",
                    "Notification",
                    "MessageDisplay",
                    "SubagentStart",
                    "SubagentStop",
                    "TaskCreated",
                    "TaskCompleted",
                    "Stop",
                    "StopFailure",
                    "Interrupt",
                    "TeammateIdle",
                    "InstructionsLoaded",
                    "ConfigChange",
                    "CwdChanged",
                    "DirectoryAdded",
                    "FileChanged",
                    "WorktreeCreate",
                    "WorktreeRemove",
                    "PreCompact",
                    "PostCompact",
                    "PreModelSwitch",
                    "PostModelSwitch",
                    "Elicitation",
                    "ElicitationResult",
                    "SessionEnd");

    /** Campo obrigatório de cada tipo. */
    private static final Map<String, List<String>> REQUIRED =
            Map.of(
                    "command", List.of("command"),
                    "http", List.of("url"),
                    "mcp_tool", List.of("server", "tool"),
                    "prompt", List.of("prompt"),
                    "agent", List.of("prompt"));

    private static final Set<String> COMMON =
            Set.of("type", "if", "timeout", "statusMessage", "once");

    private static final Map<String, Set<String>> FIELDS =
            Map.of(
                    "command",
                            Set.of("command", "args", "async", "asyncRewake", "shell", "onFailure"),
                    "http", Set.of("url", "headers", "allowedEnvVars", "onFailure"),
                    "mcp_tool", Set.of("server", "tool", "input", "onFailure"),
                    "prompt", Set.of("prompt", "model"),
                    "agent", Set.of("prompt", "model"));

    private final ConfigFiles files;
    private final ChangeService changes;
    private final InventoryService inventory;

    HookService(ConfigFiles files, ChangeService changes, InventoryService inventory) {
        this.files = files;
        this.changes = changes;
        this.inventory = inventory;
    }

    /** Posição no arquivo, com a impressão do conteúdo para não editar outro por engano. */
    record HookRef(ConfigTarget target, String event, int group, int index, String fingerprint) {}

    /**
     * @param fields sem os valores de cabeçalhos; textos com credenciais ocultas
     * @param hidden tem valores ocultos, que são mantidos se não forem trocados
     */
    record Hook(
            HookRef ref,
            String matcher,
            Map<String, Object> fields,
            boolean hidden,
            List<String> risks,
            List<String> conflicts) {}

    record HookFile(
            ConfigTarget target, String label, boolean exists, String hash, String problem) {}

    record Hooks(
            List<Hook> hooks,
            List<HookFile> files,
            List<InventoryItem> managed,
            List<String> events) {}

    Hooks list(String projectId) {
        var all = inventory.read(projectId);
        var hooks = new ArrayList<Hook>();
        var opened = new ArrayList<HookFile>();
        for (var target : SettingsService.targets(projectId, all.personalIncluded())) {
            var file = files.settings(target);
            opened.add(
                    new HookFile(
                            target,
                            target.settingsLabel(),
                            file.exists(),
                            file.hash(),
                            file.problem()));
            if (file.json() != null) {
                collect(target, file.json().root().path("hooks"), hooks);
            }
        }
        return new Hooks(
                withConflicts(hooks),
                opened,
                all.items().stream()
                        .filter(item ->
                                item.kind() == InventoryItem.Kind.HOOK
                                        && item.scope() == Scope.MANAGED)
                        .toList(),
                EVENTS);
    }

    private static void collect(ConfigTarget target, JsonNode events, List<Hook> hooks) {
        for (var event : events.properties()) {
            var groups = event.getValue();
            for (var group = 0; group < groups.size(); group++) {
                var handlers = groups.get(group).path("hooks");
                for (var index = 0; index < handlers.size(); index++) {
                    var handler = handlers.get(index);
                    var shown = shown(handler);
                    hooks.add(
                            new Hook(
                                    new HookRef(
                                            target, event.getKey(), group, index, print(handler)),
                                    groups.get(group).path("matcher").asString(""),
                                    shown,
                                    !JSON.valueToTree(shown).equals(handler),
                                    CommandInspector.inspect(action(handler)),
                                    List.of()));
                }
            }
        }
    }

    /** O mesmo manipulador em dois lugares roda duas vezes, porque os hooks se somam. */
    private static List<Hook> withConflicts(List<Hook> hooks) {
        var places = new HashMap<String, List<Hook>>();
        for (var hook : hooks) {
            places.computeIfAbsent(
                            hook.ref().event()
                                    + "\0"
                                    + hook.matcher()
                                    + "\0"
                                    + hook.ref().fingerprint(),
                            key -> new ArrayList<>())
                    .add(hook);
        }
        return hooks.stream()
                .map(hook -> {
                    var same =
                            places.get(
                                    hook.ref().event()
                                            + "\0"
                                            + hook.matcher()
                                            + "\0"
                                            + hook.ref().fingerprint());
                    return same.size() == 1
                            ? hook
                            : new Hook(
                                    hook.ref(),
                                    hook.matcher(),
                                    hook.fields(),
                                    hook.hidden(),
                                    hook.risks(),
                                    same.stream()
                                            .filter(other -> other != hook)
                                            .map(other -> other.ref().target().settingsLabel())
                                            .toList());
                })
                .toList();
    }

    /** Cria, ou altera quando {@code current} aponta um existente. */
    Preview planSave(
            HookRef current,
            ConfigTarget target,
            String event,
            String matcher,
            Map<String, Object> fields,
            String baseHash) {
        var file = files.settings(target);
        ConfigFiles.requireSame(file, baseHash);
        var json = file.require();
        ObjectNode handler;
        if (current == null) {
            handler = JSON.createObjectNode();
        } else {
            if (!current.target().equals(target)) {
                throw ApiException.rejected(
                        "INVALID_TARGET", "Para mudar de arquivo, copie o hook.");
            }
            handler = (ObjectNode) find(json, current).deepCopy();
        }
        merge(handler, fields);
        if (current != null) {
            requireSameHost((ObjectNode) find(json, current), handler, fields);
        }
        requireValid(event, handler);
        JsonText after;
        if (current != null
                && current.event().equals(event)
                && matcherOf(json, current).equals(matcher)) {
            after = replace(json, current, handler);
        } else {
            after = add(current == null ? json : remove(json, current), event, matcher, handler);
        }
        return plan(
                target,
                current == null ? "hook.create" : "hook.update",
                (current == null ? "Criar hook em " : "Alterar hook em ") + event,
                files.change(target, file, after),
                handler);
    }

    Preview planRemove(HookRef ref) {
        var file = files.settings(ref.target());
        var json = file.require();
        find(json, ref);
        return changes.plan(
                Draft.of(
                        "hook.remove",
                        ref.target().projectId(),
                        "Remover hook de " + ref.event(),
                        List.of(files.change(ref.target(), file, remove(json, ref)))));
    }

    Preview planCopy(HookRef ref, ConfigTarget target) {
        var source = files.settings(ref.target()).require();
        var handler = (ObjectNode) find(source, ref);
        if (!print((JsonNode) JSON.valueToTree(shown(handler))).equals(ref.fingerprint())) {
            throw ApiException.rejected(
                    "HAS_SECRET",
                    "Este hook parece ter uma credencial no texto. Troque por uma variável de ambiente"
                            + " antes de copiar.");
        }
        var matcher =
                source.root()
                        .path("hooks")
                        .path(ref.event())
                        .path(ref.group())
                        .path("matcher")
                        .asString("");
        var file = files.settings(target);
        return plan(
                target,
                "hook.copy",
                "Copiar hook de " + ref.event(),
                files.change(target, file, add(file.require(), ref.event(), matcher, handler)),
                handler);
    }

    private Preview plan(
            ConfigTarget target, String type, String title, FileChange change, JsonNode handler) {
        var warnings = new ArrayList<String>();
        if (handler.path("type").asString("").equals("command")) {
            warnings.add(
                    "Este comando vai rodar sozinho no seu computador sempre que o evento acontecer.");
        }
        CommandInspector.inspect(action(handler))
                .forEach(risk ->
                        warnings.add("Atenção: " + risk.toLowerCase(java.util.Locale.ROOT) + "."));
        if (target.scope() == Scope.PROJECT) {
            warnings.add(
                    "O arquivo costuma ir para o Git: quem usar o projeto também terá este hook.");
        }
        return changes.plan(
                Draft.of(type, target.projectId(), title, List.of(change)).warn(warnings));
    }

    // Edição do JSON
    // -------------------------------------------------------------------------------

    private static JsonNode find(JsonText json, HookRef ref) {
        var handler =
                json.root()
                        .path("hooks")
                        .path(ref.event())
                        .path(ref.group())
                        .path("hooks")
                        .path(ref.index());
        if (!handler.isObject() || !print(handler).equals(ref.fingerprint())) {
            throw dev.aiworkspace.workspace.SafeWriter.changedOutside();
        }
        return handler;
    }

    private static String matcherOf(JsonText json, HookRef ref) {
        return json.root()
                .path("hooks")
                .path(ref.event())
                .path(ref.group())
                .path("matcher")
                .asString("");
    }

    /** Fica na mesma posição, e os vizinhos não mudam. */
    private static JsonText replace(JsonText json, HookRef ref, ObjectNode handler) {
        var groups = arrayAt(json, ref.event());
        ((ArrayNode) groups.get(ref.group()).path("hooks")).set(ref.index(), handler);
        return json.set(List.of("hooks", ref.event()), groups);
    }

    /** Junta ao grupo de mesmo filtro, para não multiplicar grupos iguais. */
    static JsonText add(JsonText json, String event, String matcher, ObjectNode handler) {
        var groups = arrayAt(json, event);
        for (var group : groups) {
            if (group.path("matcher").asString("").equals(matcher)
                    && group.path("hooks").isArray()) {
                ((ArrayNode) group.path("hooks")).add(handler);
                return json.set(List.of("hooks", event), groups);
            }
        }
        var group = JSON.createObjectNode();
        if (!matcher.isBlank()) {
            group.put("matcher", matcher);
        }
        group.putArray("hooks").add(handler);
        groups.add(group);
        return json.set(List.of("hooks", event), groups);
    }

    /** Grupos e eventos que ficarem vazios saem junto. */
    private static JsonText remove(JsonText json, HookRef ref) {
        var groups = arrayAt(json, ref.event());
        var handlers = (ArrayNode) groups.get(ref.group()).path("hooks");
        handlers.remove(ref.index());
        if (handlers.isEmpty()) {
            groups.remove(ref.group());
        }
        if (!groups.isEmpty()) {
            return json.set(List.of("hooks", ref.event()), groups);
        }
        return json.root().path("hooks").size() == 1
                ? json.remove(List.of("hooks"))
                : json.remove(List.of("hooks", ref.event()));
    }

    private static ArrayNode arrayAt(JsonText json, String event) {
        var node = json.root().path("hooks").path(event);
        if (node.isMissingNode()) {
            return JSON.createArrayNode();
        }
        if (!node.isArray()) {
            throw ApiException.rejected(
                    "READ_ONLY", "Os hooks de " + event + " têm um formato inesperado.");
        }
        return (ArrayNode) node.deepCopy();
    }

    /** Campo nulo sai; valor oculto que voltou igual é mantido como está no disco. */
    private static void merge(ObjectNode handler, Map<String, Object> fields) {
        var before = shown(handler);
        fields.forEach((name, value) -> {
            if (value == null || value.equals("") || value.equals(List.of())) {
                handler.remove(name);
            } else if (name.equals("headers")) {
                mergeHeaders(handler, value);
            } else if (!value.equals(before.get(name))) {
                requireNotHidden(name, value);
                handler.set(name, JSON.valueToTree(value));
            }
        });
    }

    /** Texto mascarado que voltasse alterado apagaria o valor real. */
    private static void requireNotHidden(String name, Object value) {
        if (String.valueOf(value).contains(Redactor.HIDDEN)) {
            throw ApiException.rejected(
                    "INVALID_HOOK",
                    "O campo " + name + " tem partes ocultas. Preencha o valor inteiro de novo.");
        }
    }

    /** Um cabeçalho oculto não pode ir para outro endereço sem que ninguém perceba. */
    private static void requireSameHost(
            JsonNode before, JsonNode after, Map<String, Object> fields) {
        if (McpServers.sameOrigin(before, after)) {
            return;
        }
        var typed = fields.get("headers") instanceof Map<?, ?> map ? map : Map.of();
        for (var header : after.path("headers").properties()) {
            var name = header.getKey();
            var retyped = typed.containsKey(name) && !Redactor.HIDDEN.equals(typed.get(name));
            if (!header.getValue().asString("").contains("$") && !retyped) {
                throw ApiException.rejected(
                        "HIDDEN_VALUES",
                        "O endereço mudou, e o valor oculto de "
                                + name
                                + " iria para ele. Preencha de novo ou remova.");
            }
        }
    }

    private static void mergeHeaders(ObjectNode handler, Object value) {
        if (!(value instanceof Map<?, ?> headers)) {
            throw ApiException.rejected("INVALID_HOOK", "Os cabeçalhos têm um formato inválido.");
        }
        var old = handler.path("headers");
        var result = JSON.createObjectNode();
        headers.forEach((name, text) -> {
            var known = old.path(String.valueOf(name));
            if (Redactor.HIDDEN.equals(text) && known.isString()) {
                result.set(String.valueOf(name), known);
            } else {
                requireNotHidden(String.valueOf(name), text);
                result.put(String.valueOf(name), String.valueOf(text));
            }
        });
        handler.set("headers", result);
    }

    static void requireValid(String event, ObjectNode handler) {
        if (!EVENTS.contains(event)) {
            throw ApiException.rejected("INVALID_HOOK", "Este evento não está na documentação.");
        }
        var type = handler.path("type").asString("");
        var required = REQUIRED.get(type);
        if (required == null) {
            throw ApiException.rejected("INVALID_HOOK", "Escolha um tipo de hook.");
        }
        for (var field : required) {
            if (handler.path(field).asString("").isBlank()) {
                throw ApiException.rejected("INVALID_HOOK", "Falta preencher: " + field + ".");
            }
        }
        // Trocar de tipo deixaria campos do antigo, que não valem no novo.
        for (var other : FIELDS.entrySet()) {
            for (var field : other.getValue()) {
                if (!FIELDS.get(type).contains(field) && !COMMON.contains(field)) {
                    handler.remove(field);
                }
            }
        }
        var headers = handler.path("headers");
        for (var header : headers.properties()) {
            var text = header.getValue().asString("");
            if (Redactor.isSensitiveName(header.getKey()) && !text.contains("$")) {
                throw ApiException.rejected(
                        "HAS_SECRET",
                        "Não grave credenciais no arquivo. Em "
                                + header.getKey()
                                + ", use uma variável de ambiente, como ${MEU_TOKEN}.");
            }
        }
    }

    // Exibição
    // -------------------------------------------------------------------------------------

    private static Map<String, Object> shown(JsonNode handler) {
        var result = new LinkedHashMap<String, Object>();
        for (var field : handler.properties()) {
            result.put(field.getKey(), shown(field.getKey(), field.getValue()));
        }
        return result;
    }

    private static Object shown(String name, JsonNode value) {
        if (value.isString()) {
            return Redactor.redact(value.asString());
        }
        if (value.isArray()) {
            return value.valueStream().map(item -> shown(name, item)).toList();
        }
        if (value.isObject()) {
            var result = new LinkedHashMap<String, Object>();
            for (var field : value.properties()) {
                var text = field.getValue().asString("");
                result.put(
                        field.getKey(),
                        name.equals("headers") && !text.contains("$")
                                ? Redactor.HIDDEN
                                : shown(field.getKey(), field.getValue()));
            }
            return result;
        }
        return JSON.treeToValue(value, Object.class);
    }

    /** Tem algo que a tela mostraria oculto. */
    static boolean hasHidden(JsonNode handler) {
        return !JSON.valueToTree(shown(handler)).equals(handler);
    }

    static String action(JsonNode handler) {
        var parts = new ArrayList<String>();
        for (var field : List.of("command", "url", "prompt")) {
            parts.add(handler.path(field).asString(""));
        }
        handler.path("args").forEach(argument -> parts.add(argument.asString("")));
        return String.join(" ", parts).strip();
    }

    static String print(JsonNode handler) {
        return Hashes.sha256(JSON.writeValueAsString(handler).getBytes(StandardCharsets.UTF_8));
    }
}
