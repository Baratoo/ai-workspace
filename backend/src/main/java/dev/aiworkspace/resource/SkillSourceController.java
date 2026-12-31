package dev.aiworkspace.resource;

import dev.aiworkspace.resource.GitHubClient.Repository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Repositórios que o usuário guarda como fonte de Skills, e a pesquisa por novos. */
@RestController
@RequestMapping("/api/skill-sources")
class SkillSourceController {

    private final JdbcClient jdbc;
    private final GitHubClient github;

    SkillSourceController(JdbcClient jdbc, GitHubClient github) {
        this.jdbc = jdbc;
        this.github = github;
    }

    @GetMapping
    List<String> findAll() {
        return jdbc.sql("SELECT repository FROM skill_source ORDER BY repository")
                .query(String.class)
                .list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void add(@Valid @RequestBody AddRequest request) {
        var url = GitHubUrl.parse(request.url());
        jdbc.sql("INSERT OR IGNORE INTO skill_source VALUES (?, ?)")
                .params(url.owner() + "/" + url.repository(), Instant.now().toString())
                .update();
    }

    @DeleteMapping("/{owner}/{repository}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable String owner, @PathVariable String repository) {
        jdbc.sql("DELETE FROM skill_source WHERE repository = ?")
                .param(owner + "/" + repository)
                .update();
    }

    @GetMapping("/search")
    List<Repository> search(@RequestParam @NotBlank @Size(max = 100) String query) {
        return github.searchSkillRepositories(query);
    }

    record AddRequest(@NotBlank @Size(max = 2_000) String url) {}
}
