package dev.aiworkspace.resource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GitHubUrlTest {

    @Test
    void understandsRepositoryFolderAndFile() {
        assertThat(GitHubUrl.parse(" https://github.com/dona/repo.git "))
                .isEqualTo(new GitHubUrl("dona", "repo", List.of()));
        assertThat(GitHubUrl.parse("https://github.com/dona/repo/tree/main/skills/a?x=1#y"))
                .isEqualTo(new GitHubUrl("dona", "repo", List.of("main", "skills", "a")));
        assertThat(GitHubUrl.parse("github.com/dona/repo/blob/main/a%20b/SKILL.md"))
                .isEqualTo(new GitHubUrl("dona", "repo", List.of("main", "a b", "SKILL.md")));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "http://github.com/dona/repo",
                "https://github.com.evil.example/dona/repo",
                "https://evil.example/github.com/dona/repo",
                "https://github.com@evil.example/dona/repo",
                "https://user:senha@github.com/dona/repo",
                "https://github.com:8443/dona/repo",
                "https://github.com/dona",
                "https://github.com/dona/..",
                "https://github.com/dona/repo/tree/main/../../x",
                "https://github.com/dona/repo/tree/main/%2e%2e/x",
                "https://github.com/dona/repo/tree/main/..%2f..%2fx",
                "https://github.com/dona/repo/tree/main/a%5cb",
                "https://github.com/dona/repo/issues/1",
                "https://api.github.com/dona/repo",
                "file:///C:/x",
                "javascript:alert(1)"
            })
    void refusesEverythingElse(String url) {
        assertThatThrownBy(() -> GitHubUrl.parse(url)).hasMessageContaining("INVALID_URL");
    }
}
