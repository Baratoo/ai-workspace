package dev.aiworkspace.project;

import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.TestFiles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class ProjectDiscoveryTest {

    @TempDir Path root;

    private final ProjectDiscovery discovery = new ProjectDiscovery();

    @Test
    void findsProjectsByClaudeGitAndTechnologySignals() throws Exception {
        TestFiles.write(root.resolve("a/CLAUDE.md"), "");
        Files.createDirectories(root.resolve("b/.git"));
        TestFiles.write(root.resolve("c/ERP.dproj"), "");
        TestFiles.write(root.resolve("d/leia-me.txt"), "");

        var result = discovery.find(root);

        assertThat(names(result)).containsExactly("a", "b", "c");
        assertThat(result.found().get(0).markers().claude()).isTrue();
        assertThat(result.found().get(1).markers().git()).isTrue();
        assertThat(result.found().get(2).markers().technologies()).containsExactly("Delphi");
        assertThat(result.partial()).isFalse();
    }

    @Test
    void countsMonorepoOnceButDescendsFromTheChosenRoot() throws Exception {
        TestFiles.write(root.resolve("CLAUDE.md"), "");
        TestFiles.write(root.resolve("mono/package.json"), "");
        TestFiles.write(root.resolve("mono/backend/pom.xml"), "");

        assertThat(names(discovery.find(root))).containsExactly("", "mono");
    }

    @Test
    void looksThreeLevelsDeepAndSkipsDependencies() throws Exception {
        TestFiles.write(root.resolve("cliente/grupo/app/pom.xml"), "");
        TestFiles.write(root.resolve("cliente/grupo/x/longe/pom.xml"), "");
        TestFiles.write(root.resolve("web/node_modules/lib/package.json"), "");
        TestFiles.write(root.resolve(".cache/lib/package.json"), "");

        assertThat(names(discovery.find(root))).containsExactly("cliente/grupo/app");
    }

    @Test
    void reportsPartialResultWhenLimitIsReached() throws Exception {
        TestFiles.write(root.resolve("a/pom.xml"), "");
        TestFiles.write(root.resolve("b/pom.xml"), "");

        assertThat(new ProjectDiscovery(2, Duration.ofSeconds(10)).find(root).partial()).isTrue();
        assertThat(new ProjectDiscovery(100, Duration.ZERO).find(root).partial()).isTrue();
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void doesNotFollowJunctions(@TempDir Path outside) throws Exception {
        TestFiles.write(outside.resolve("app/pom.xml"), "");
        TestFiles.createJunction(root.resolve("atalho"), outside);

        assertThat(discovery.find(root).found()).isEmpty();
    }

    private List<String> names(ProjectDiscovery.Result result) {
        return result.found().stream()
                .map(item -> root.relativize(item.path()).toString().replace('\\', '/'))
                .toList();
    }
}
