package dev.aiworkspace.skill;

import dev.aiworkspace.claude.InventoryItem.Kind;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.skill.InstalledSkillService.Details;
import dev.aiworkspace.skill.InstalledSkillService.FileContent;
import dev.aiworkspace.skill.InstalledSkillService.SkillList;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects/{projectId}/skills")
class SkillController {

    private final InstalledSkillService service;

    SkillController(InstalledSkillService service) {
        this.service = service;
    }

    @GetMapping
    SkillList list(@PathVariable String projectId) {
        return service.list(projectId);
    }

    @GetMapping("/details")
    Details details(
            @PathVariable String projectId,
            @RequestParam Kind kind,
            @RequestParam Scope scope,
            @RequestParam String name) {
        return service.details(projectId, kind, scope, name);
    }

    @GetMapping("/file")
    FileContent file(
            @PathVariable String projectId,
            @RequestParam Kind kind,
            @RequestParam Scope scope,
            @RequestParam String name,
            @RequestParam String path) {
        return service.file(projectId, kind, scope, name, path);
    }
}
