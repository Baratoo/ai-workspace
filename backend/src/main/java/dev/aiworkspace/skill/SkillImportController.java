package dev.aiworkspace.skill;

import dev.aiworkspace.skill.ImportedSkillService.Removed;
import dev.aiworkspace.skill.InstalledSkillService.FileContent;
import dev.aiworkspace.skill.SkillImportService.Preview;
import dev.aiworkspace.skill.SkillImportService.Source;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects/{projectId}")
class SkillImportController {

    private final SkillImportService imports;
    private final ImportedSkillService imported;

    SkillImportController(SkillImportService imports, ImportedSkillService imported) {
        this.imports = imports;
        this.imported = imported;
    }

    @PostMapping("/skill-imports")
    Source open(@PathVariable String projectId, @Valid @RequestBody OpenRequest request) {
        return imports.open(projectId, request.url());
    }

    @PostMapping("/skill-imports/{id}/prepare")
    Preview prepare(
            @PathVariable String projectId,
            @PathVariable String id,
            @Valid @RequestBody PrepareRequest request) {
        return imports.prepare(projectId, id, request.path());
    }

    @GetMapping("/skill-imports/{id}/file")
    FileContent file(
            @PathVariable String projectId, @PathVariable String id, @RequestParam String path) {
        return imports.file(projectId, id, path);
    }

    @PostMapping("/skill-imports/{id}/install")
    @ResponseStatus(HttpStatus.CREATED)
    Installed install(
            @PathVariable String projectId,
            @PathVariable String id,
            @Valid @RequestBody InstallRequest request) {
        return new Installed(imports.install(projectId, id, request.fingerprint()));
    }

    @DeleteMapping("/skills/imported/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable String projectId, @PathVariable String name) {
        imported.remove(projectId, name);
    }

    @GetMapping("/skills/removed")
    List<Removed> removed(@PathVariable String projectId) {
        return imported.removed(projectId);
    }

    @PostMapping("/skills/removed/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void restore(@PathVariable String projectId, @PathVariable String id) {
        imported.restore(projectId, id);
    }

    record OpenRequest(@NotBlank @Size(max = 2_000) String url) {}

    record PrepareRequest(@NotNull String path) {}

    record InstallRequest(@NotBlank String fingerprint) {}

    record Installed(String name) {}
}
