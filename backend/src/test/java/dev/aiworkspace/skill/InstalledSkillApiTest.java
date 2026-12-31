package dev.aiworkspace.skill;

import static dev.aiworkspace.TestFiles.write;
import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.BackendTest;
import dev.aiworkspace.TestFiles;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class InstalledSkillApiTest extends BackendTest {

    @TempDir Path temp;
    private Path project;
    private String base;

    @BeforeEach
    void createProject() throws Exception {
        project = Files.createDirectory(temp.toRealPath().resolve("app"));
        write(temp.resolve("segredo.txt"), "segredo");
        write(
                project.resolve(".claude/skills/deploy/SKILL.md"),
                "---\ndescription: Publica\nallowed-tools: Bash(git *)\n---\nuse o script");
        write(project.resolve(".claude/skills/deploy/scripts/run.sh"), "echo oi");
        write(project.resolve(".claude/commands/front/tela.md"), "comando !`git status`");
        base = "/api/projects/" + addProject(project) + "/skills";
    }

    @Test
    void listsSkillsAndCommandsWithDetails() throws Exception {
        assertThat(get(base).get("items")).hasSize(2);

        var details = get(base + "/details?kind=SKILL&scope=PROJECT&name=deploy");
        assertThat(details.get("files").toString()).contains("SKILL.md", "scripts/run.sh");
        assertThat(details.get("findings").toString())
                .contains("SCRIPTS", "ALLOWED_TOOLS", "Bash(git *)");
        assertThat(file("kind=SKILL&scope=PROJECT&name=deploy", "scripts/run.sh"))
                .contains("echo oi");

        var command = get(base + "/details?kind=COMMAND&scope=PROJECT&name=front:tela");
        assertThat(command.get("findings").toString()).contains("LOAD_COMMANDS", "git status");
        assertThat(file("kind=COMMAND&scope=PROJECT&name=front:tela", "SKILL.md"))
                .contains("comando");
    }

    @Test
    void neverLeavesTheSkillFolder() throws Exception {
        for (var path : new String[] {"../../../../segredo.txt", "C:/Windows/win.ini", "NUL"}) {
            assertThat(file("kind=SKILL&scope=PROJECT&name=deploy", path))
                    .as(path)
                    .contains("\"text\":null");
        }
        for (var name : new String[] {"..", "../commands", "inexistente"}) {
            var query = "/details?kind=SKILL&scope=PROJECT&name=" + encode(name);
            assertThat(send(request(base + query)).statusCode()).as(name).isEqualTo(404);
        }
    }

    @Test
    void personalSkillNeedsConsent() throws Exception {
        write(CLAUDE_HOME.resolve("skills/minha/SKILL.md"), "pessoal");
        try {
            var query = "/details?kind=SKILL&scope=USER&name=minha";
            assertThat(send(request(base + query)).statusCode()).isEqualTo(404);
        } finally {
            org.springframework.util.FileSystemUtils.deleteRecursively(CLAUDE_HOME);
            Files.createDirectories(CLAUDE_HOME);
        }
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    void linksInsideASkillAreListedButNotRead() throws Exception {
        var outside = Files.createDirectory(temp.toRealPath().resolve("fora"));
        write(outside.resolve("x.txt"), "segredo");
        TestFiles.createJunction(project.resolve(".claude/skills/deploy/atalho"), outside);

        var details = get(base + "/details?kind=SKILL&scope=PROJECT&name=deploy");

        assertThat(details.get("files").toString())
                .contains("{\"path\":\"atalho\",\"size\":null,\"readable\":false}")
                .doesNotContain("x.txt");
        assertThat(file("kind=SKILL&scope=PROJECT&name=deploy", "atalho/x.txt"))
                .doesNotContain("segredo");
    }

    private String file(String skill, String path) throws Exception {
        return get(base + "/file?" + skill + "&path=" + encode(path)).toString();
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
