package dev.aiworkspace.resource;

import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.resource.ImportService.Opened;
import dev.aiworkspace.resource.ImportService.Prepared;
import dev.aiworkspace.resource.ImportedSkillService.Removed;
import dev.aiworkspace.resource.ResourceReader.FileContent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ImportController {

    private final ImportService imports;
    private final ImportedSkillService imported;

    ImportController(ImportService imports, ImportedSkillService imported) {
        this.imports = imports;
        this.imported = imported;
    }

    @PostMapping("/api/imports")
    Opened open(@Valid @RequestBody OpenRequest request) {
        return imports.open(request.kind(), request.url());
    }

    /** Só a camada desktop chama, após o seletor nativo; o proxy bloqueia a interface. */
    @PostMapping("/api/imports/local")
    Opened openLocal(@Valid @RequestBody LocalRequest request) {
        return imports.openLocal(request.kind(), request.path());
    }

    @PostMapping("/api/imports/{id}/prepare")
    Prepared prepare(@PathVariable String id, @Valid @RequestBody PrepareRequest request) {
        return imports.prepare(
                id,
                request.path(),
                request.scope(),
                request.projectId(),
                Boolean.TRUE.equals(request.replace()));
    }

    @GetMapping("/api/imports/{id}/file")
    FileContent file(@PathVariable String id, @RequestParam String path) {
        return imports.file(id, path);
    }

    @GetMapping("/api/projects/{projectId}/skills/removed")
    List<Removed> removed(@PathVariable String projectId) {
        return imported.removed(projectId);
    }

    @PostMapping("/api/projects/{projectId}/skills/removed/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void restore(@PathVariable String projectId, @PathVariable String id) {
        imported.restore(projectId, id);
    }

    record OpenRequest(@NotNull ResourceKind kind, @NotBlank @Size(max = 2_000) String url) {}

    record LocalRequest(@NotNull ResourceKind kind, @NotBlank String path) {}

    record PrepareRequest(
            @NotNull String path, @NotNull Scope scope, String projectId, Boolean replace) {}
}
