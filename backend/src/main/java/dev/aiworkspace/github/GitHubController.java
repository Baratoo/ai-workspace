package dev.aiworkspace.github;

import dev.aiworkspace.github.GitHubService.Page;
import dev.aiworkspace.github.GitHubService.Remote;
import dev.aiworkspace.github.GitHubService.Repositories;
import dev.aiworkspace.github.GitHubService.Repository;
import dev.aiworkspace.github.GitHubService.SkillFile;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class GitHubController {

    private static final String REPOSITORY = "/api/github/repositories/{owner}/{name}";

    private final GitHubService github;

    GitHubController(GitHubService github) {
        this.github = github;
    }

    @GetMapping("/api/projects/{projectId}/github")
    List<Remote> remotes(@PathVariable String projectId) {
        return github.remotes(projectId);
    }

    @GetMapping("/api/github/repositories")
    Repositories repositories(@RequestParam(defaultValue = "1") @Min(1) @Max(1_000) int page) {
        return github.repositories(page);
    }

    @GetMapping(REPOSITORY)
    Repository repository(@PathVariable String owner, @PathVariable String name) {
        return github.repository(new RepositoryName(owner, name));
    }

    @GetMapping(REPOSITORY + "/pulls")
    Page pulls(
            @PathVariable String owner,
            @PathVariable String name,
            @RequestParam(defaultValue = "open") String state,
            @RequestParam(defaultValue = "1") @Min(1) @Max(1_000) int page) {
        return github.pulls(new RepositoryName(owner, name), state, page);
    }

    @GetMapping(REPOSITORY + "/issues")
    Page issues(
            @PathVariable String owner,
            @PathVariable String name,
            @RequestParam(defaultValue = "open") String state,
            @RequestParam(defaultValue = "1") @Min(1) @Max(1_000) int page) {
        return github.issues(new RepositoryName(owner, name), state, page);
    }

    @GetMapping(REPOSITORY + "/commits")
    Page commits(
            @PathVariable String owner,
            @PathVariable String name,
            @RequestParam(required = false) String branch,
            @RequestParam(defaultValue = "1") @Min(1) @Max(1_000) int page) {
        return github.commits(new RepositoryName(owner, name), branch, page);
    }

    @GetMapping(REPOSITORY + "/branches")
    Page branches(
            @PathVariable String owner,
            @PathVariable String name,
            @RequestParam(defaultValue = "1") @Min(1) @Max(1_000) int page) {
        return github.branches(new RepositoryName(owner, name), page);
    }

    @GetMapping(REPOSITORY + "/releases")
    Page releases(
            @PathVariable String owner,
            @PathVariable String name,
            @RequestParam(defaultValue = "1") @Min(1) @Max(1_000) int page) {
        return github.releases(new RepositoryName(owner, name), page);
    }

    @GetMapping(REPOSITORY + "/runs")
    Page runs(
            @PathVariable String owner,
            @PathVariable String name,
            @RequestParam(defaultValue = "1") @Min(1) @Max(1_000) int page) {
        return github.runs(new RepositoryName(owner, name), page);
    }

    @GetMapping(REPOSITORY + "/checks")
    Page checks(@PathVariable String owner, @PathVariable String name, @RequestParam String sha) {
        return github.checks(new RepositoryName(owner, name), sha);
    }

    @GetMapping("/api/github/skills")
    List<SkillFile> searchSkills(@RequestParam @NotBlank @Size(max = 100) String query) {
        return github.searchSkills(query);
    }
}
