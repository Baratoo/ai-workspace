package dev.aiworkspace.git;

import dev.aiworkspace.git.GitReader.ChangedFile;
import dev.aiworkspace.git.GitReader.Commit;
import dev.aiworkspace.git.GitService.FileVersions;
import dev.aiworkspace.git.GitService.Overview;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects/{projectId}/git")
class GitController {

    private final GitService service;

    GitController(GitService service) {
        this.service = service;
    }

    @GetMapping
    GitStatus status(@PathVariable String projectId) {
        return service.status(projectId);
    }

    @GetMapping("/overview")
    Overview overview(@PathVariable String projectId) {
        return service.overview(projectId);
    }

    @GetMapping("/log")
    List<Commit> log(
            @PathVariable String projectId,
            @RequestParam(required = false) String branch,
            @RequestParam(required = false) String path,
            @RequestParam(defaultValue = "0") @Min(0) int skip,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        return service.log(projectId, branch, path, skip, limit);
    }

    @GetMapping("/commit")
    Commit commit(@PathVariable String projectId, @RequestParam String hash) {
        return service.commit(projectId, hash);
    }

    @GetMapping("/compare")
    List<ChangedFile> compare(
            @PathVariable String projectId, @RequestParam String from, @RequestParam String to) {
        return service.compare(projectId, from, to);
    }

    @GetMapping("/file")
    FileVersions file(
            @PathVariable String projectId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String oldPath,
            @RequestParam String path) {
        return service.file(projectId, from, to, oldPath, path);
    }
}
