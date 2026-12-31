package dev.aiworkspace.instructions;

import dev.aiworkspace.instructions.InstructionsService.Document;
import dev.aiworkspace.instructions.InstructionsService.Summary;
import dev.aiworkspace.workspace.FileBackups.Backup;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects/{projectId}/instructions")
class InstructionsController {

    private final InstructionsService service;

    InstructionsController(InstructionsService service) {
        this.service = service;
    }

    @GetMapping
    List<Summary> list(@PathVariable String projectId) {
        return service.list(projectId);
    }

    @GetMapping("/{key}")
    Document open(@PathVariable String projectId, @PathVariable String key) {
        return service.open(projectId, key);
    }

    @PutMapping("/{key}")
    Document save(
            @PathVariable String projectId,
            @PathVariable String key,
            @Valid @RequestBody SaveRequest request) {
        return service.save(projectId, key, request.text(), request.baseHash());
    }

    @GetMapping("/{key}/backups")
    List<Backup> backups(@PathVariable String projectId, @PathVariable String key) {
        return service.backups(projectId, key);
    }

    @GetMapping("/{key}/backups/{backupId}")
    BackupText backup(
            @PathVariable String projectId,
            @PathVariable String key,
            @PathVariable String backupId) {
        return new BackupText(service.backup(projectId, key, backupId));
    }

    @PostMapping("/{key}/backups/{backupId}/restore")
    Document restore(
            @PathVariable String projectId,
            @PathVariable String key,
            @PathVariable String backupId,
            @Valid @RequestBody RestoreRequest request) {
        return service.restore(projectId, key, backupId, request.baseHash());
    }

    /** {@code baseHash} nulo significa que o arquivo não existia quando foi aberto. */
    record SaveRequest(@NotNull String text, String baseHash) {}

    record RestoreRequest(String baseHash) {}

    record BackupText(String text) {}
}
