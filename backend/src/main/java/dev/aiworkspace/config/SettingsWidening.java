package dev.aiworkspace.config;

import dev.aiworkspace.change.FileChange;
import dev.aiworkspace.change.WideningCheck;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.JsonText;
import dev.aiworkspace.shared.TextDocument;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Compara as duas versões de um arquivo de ajustes. Na dúvida, diz que amplia: o custo é uma
 * confirmação a mais.
 */
@Component
class SettingsWidening implements WideningCheck {

    private static final JsonMapper JSON = JsonMapper.shared();

    private static final String MODE = "permissions.defaultMode";

    /** Ligar estes itens dispensa uma confirmação ou uma proteção. */
    private static final Set<String> WHEN_TRUE =
            Set.of(
                    "enableAllProjectMcpServers",
                    "skipDangerousModePermissionPrompt",
                    "skipAutoPermissionPrompt",
                    "sandbox.autoAllowBashIfSandboxed",
                    "sandbox.filesystem.disabled",
                    "sandbox.allowAppleEvents",
                    "sandbox.allowNestedUserNamespaces",
                    "sandbox.allowNewRepositories",
                    "sandbox.credentials.allowPlaintextInject",
                    "sandbox.enableWeakerNestedSandbox",
                    "sandbox.enableWeakerNetworkIsolation",
                    "sandbox.network.allowAllUnixSockets",
                    "sandbox.network.allowLocalBinding");

    /** Vale {@code true} quando ausente: tirar o {@code false} também amplia. */
    private static final String UNSANDBOXED = "sandbox.allowUnsandboxedCommands";

    /** Proteções: perder, ou desligar por cima do que a configuração pessoal liga. */
    private static final Set<String> WHEN_NOT_TRUE =
            Set.of(
                    "sandbox.enabled",
                    "sandbox.failIfUnavailable",
                    "sandbox.network.strictAllowlist",
                    "permissions.blockReadsOutsideWorkingDirectories",
                    "permissions.blockWritesOutsideWorkingDirectories",
                    "permissions.denyInsteadOfPrompting",
                    "disableAutoMode",
                    "permissions.disableBypassPermissionsMode",
                    "disableSkillShellExecution");

    private static final Set<String> WHEN_GROWS =
            Set.of(
                    "permissions.allow",
                    "permissions.additionalDirectories",
                    "enabledMcpjsonServers",
                    "sandbox.excludedCommands",
                    "sandbox.filesystem.allowWrite",
                    "sandbox.filesystem.allowRead",
                    "sandbox.network.allowedDomains",
                    "sandbox.network.allowUnixSockets",
                    "sandbox.network.allowMachLookup");

    private static final Set<String> WHEN_SHRINKS =
            Set.of(
                    "permissions.ask",
                    "permissions.deny",
                    "disabledMcpjsonServers",
                    "sandbox.credentials.envVars",
                    "sandbox.credentials.files",
                    "sandbox.filesystem.ask",
                    "sandbox.filesystem.denyRead",
                    "sandbox.filesystem.denyWrite",
                    "sandbox.network.deniedDomains");

    /** Sem a lista, tudo é aceito; com ela, só o que está escrito. */
    private static final Set<String> RESTRICTING_LISTS =
            Set.of("allowedHttpHookUrls", "httpHookAllowedEnvVars");

    /** Regras em texto livre: não dá para saber se uma mudança amplia. */
    private static final Set<String> ANY_CHANGE = Set.of("autoMode");

    private static final List<String> KEYS =
            Stream.of(
                            Set.of(MODE, UNSANDBOXED),
                            WHEN_TRUE,
                            WHEN_NOT_TRUE,
                            WHEN_GROWS,
                            WHEN_SHRINKS,
                            RESTRICTING_LISTS,
                            ANY_CHANGE)
                    .flatMap(Set::stream)
                    .toList();

    @Override
    public boolean widens(FileChange change) {
        if (!change.path().matches("(\\.claude/)?settings(\\.local)?\\.json")) {
            return false;
        }
        // Os arquivos do projeto prevalecem sobre o pessoal, que pode ser mais restrito.
        var overrides = change.path().startsWith(".claude/");
        var before = parse(change.before());
        var after = parse(change.after());
        return KEYS.stream()
                .anyMatch(key -> {
                    var path = List.of(key.split("\\."));
                    return widens(
                            key,
                            SettingsService.at(before, path),
                            SettingsService.at(after, path),
                            overrides);
                });
    }

    private static boolean widens(String key, JsonNode before, JsonNode after, boolean overrides) {
        if (Objects.equals(before, after)) {
            return false;
        }
        if (key.equals(MODE)) {
            return level(after) > level(before)
                    || (overrides
                            && before == null
                            && level(after) > SettingsService.modeLevel("plan"));
        }
        if (key.equals(UNSANDBOXED)) {
            return isFalse(before) || (isTrue(after) && (before != null || overrides));
        }
        if (WHEN_TRUE.contains(key)) {
            return isTrue(after);
        }
        if (WHEN_NOT_TRUE.contains(key)) {
            return before == null ? overrides && isFalse(after) : !isFalse(before);
        }
        if (WHEN_GROWS.contains(key)) {
            return !texts(before).containsAll(texts(after));
        }
        if (WHEN_SHRINKS.contains(key)) {
            return !texts(after).containsAll(texts(before));
        }
        if (RESTRICTING_LISTS.contains(key)) {
            return before != null && (after == null || !texts(before).containsAll(texts(after)));
        }
        return true;
    }

    private static int level(JsonNode mode) {
        return SettingsService.modeLevel(mode == null ? null : mode.asString(""));
    }

    private static boolean isTrue(JsonNode node) {
        return node != null && node.isBoolean() && node.asBoolean();
    }

    private static boolean isFalse(JsonNode node) {
        return node != null && node.isBoolean() && !node.asBoolean();
    }

    private static List<String> texts(JsonNode node) {
        return node == null || !node.isArray()
                ? List.of()
                : node.valueStream()
                        .map(item -> item.isString() ? item.asString() : item.toString())
                        .toList();
    }

    private static JsonNode parse(byte[] content) {
        try {
            return content == null
                    ? JSON.createObjectNode()
                    : JsonText.parse(TextDocument.decode(content).text()).root();
        } catch (ApiException e) {
            return JSON.createObjectNode();
        }
    }
}
