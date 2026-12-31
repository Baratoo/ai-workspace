package dev.aiworkspace.config;

import dev.aiworkspace.change.ChangeService.Preview;
import dev.aiworkspace.change.OperationHistory.Version;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.config.HookService.HookRef;
import dev.aiworkspace.config.HookService.Hooks;
import dev.aiworkspace.config.McpService.Command;
import dev.aiworkspace.config.McpService.Mcp;
import dev.aiworkspace.config.SettingsService.Settings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Hooks, ajustes, permissões e MCP. As rotas de mudança só devolvem uma prévia. */
@RestController
@RequestMapping("/api/config")
class ConfigController {

    private final HookService hooks;
    private final SettingsService settings;
    private final McpService mcp;

    ConfigController(HookService hooks, SettingsService settings, McpService mcp) {
        this.hooks = hooks;
        this.settings = settings;
        this.mcp = mcp;
    }

    record HookSave(
            HookRef current,
            @NotNull ConfigTarget target,
            @NotBlank String event,
            String matcher,
            @NotNull Map<String, Object> fields,
            String baseHash) {}

    record HookRequest(@NotNull HookRef ref, ConfigTarget target) {}

    record SettingSave(
            @NotNull ConfigTarget target, @NotBlank String key, Object value, String baseHash) {}

    record ListChange(
            @NotNull ConfigTarget target,
            @NotBlank String key,
            String add,
            String remove,
            Integer removeAt,
            String baseHash) {}

    record Restore(@NotNull ConfigTarget target, @NotBlank String operationId) {}

    record ServerSave(
            @NotBlank String projectId,
            String current,
            @NotBlank String name,
            @NotNull Map<String, Object> fields,
            String baseHash) {}

    record ServerRequest(
            @NotBlank String projectId, @NotBlank String name, String targetId, Boolean replace) {}

    record CommandRequest(
            @NotBlank String action,
            @NotBlank String projectId,
            @NotNull Scope scope,
            @NotBlank String name,
            Map<String, Object> fields) {}

    @GetMapping("/hooks")
    Hooks hooks(@RequestParam String projectId) {
        return hooks.list(projectId);
    }

    @PostMapping("/hooks/save")
    Preview saveHook(@Valid @RequestBody HookSave request) {
        return hooks.planSave(
                request.current(),
                request.target(),
                request.event(),
                request.matcher() == null ? "" : request.matcher().strip(),
                request.fields(),
                request.baseHash());
    }

    @PostMapping("/hooks/remove")
    Preview removeHook(@Valid @RequestBody HookRequest request) {
        return hooks.planRemove(request.ref());
    }

    @PostMapping("/hooks/copy")
    Preview copyHook(@Valid @RequestBody HookRequest request) {
        return hooks.planCopy(request.ref(), request.target());
    }

    @GetMapping("/settings")
    Settings settings(@RequestParam String projectId) {
        return settings.read(projectId);
    }

    @PostMapping("/settings/save")
    Preview saveSetting(@Valid @RequestBody SettingSave request) {
        return settings.planSet(
                request.target(), request.key(), request.value(), request.baseHash());
    }

    @PostMapping("/settings/list")
    Preview changeList(@Valid @RequestBody ListChange request) {
        return settings.planListChange(
                request.target(),
                request.key(),
                request.add(),
                request.remove(),
                request.removeAt(),
                request.baseHash());
    }

    @GetMapping("/settings/versions")
    List<Version> versions(
            @RequestParam Scope scope, @RequestParam(required = false) String projectId) {
        return settings.versions(new ConfigTarget(scope, projectId));
    }

    @PostMapping("/settings/restore")
    Preview restore(@Valid @RequestBody Restore request) {
        return settings.planRestore(request.target(), request.operationId());
    }

    @GetMapping("/mcp")
    Mcp mcp(@RequestParam String projectId) {
        return mcp.list(projectId);
    }

    @PostMapping("/mcp/save")
    Preview saveServer(@Valid @RequestBody ServerSave request) {
        return mcp.planSave(
                request.projectId(),
                request.current(),
                request.name(),
                request.fields(),
                request.baseHash());
    }

    @PostMapping("/mcp/remove")
    Preview removeServer(@Valid @RequestBody ServerRequest request) {
        return mcp.planRemove(request.projectId(), request.name());
    }

    @PostMapping("/mcp/copy")
    Preview copyServer(@Valid @RequestBody ServerRequest request) {
        return mcp.planCopy(
                request.projectId(),
                request.name(),
                request.targetId(),
                Boolean.TRUE.equals(request.replace()));
    }

    /** Só para o processo principal: a rota não está na lista da interface. */
    @PostMapping("/mcp/command")
    Command command(@Valid @RequestBody CommandRequest request) {
        return switch (request.action()) {
            case "add" ->
                    mcp.add(
                            request.projectId(),
                            request.scope(),
                            request.name(),
                            request.fields() == null ? Map.of() : request.fields());
            case "remove" -> mcp.remove(request.projectId(), request.scope(), request.name());
            case "check" -> mcp.check(request.projectId(), request.scope(), request.name());
            default ->
                    throw dev.aiworkspace.shared.ApiException.rejected(
                            "INVALID_ACTION", "Ação desconhecida.");
        };
    }
}
