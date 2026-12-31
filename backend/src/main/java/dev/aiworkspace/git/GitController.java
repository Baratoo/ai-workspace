package dev.aiworkspace.git;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class GitController {

    private final GitService service;

    GitController(GitService service) {
        this.service = service;
    }

    @GetMapping("/api/projects/{id}/git")
    GitStatus status(@PathVariable String id) {
        return service.status(id);
    }
}
