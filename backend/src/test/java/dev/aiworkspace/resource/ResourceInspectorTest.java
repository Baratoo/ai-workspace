package dev.aiworkspace.resource;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ResourceInspectorTest {

    @Test
    void plainSkillOnlyLacksLicense() {
        assertThat(codes(inspect("---\nname: x\n---\nTexto."))).containsExactly("NO_LICENSE");
        assertThat(inspect("---\nlicense: MIT\n---\nTexto.")).isEmpty();
    }

    @Test
    void listsScriptsBinariesAndShebang() {
        var findings =
                inspect(
                        "---\nlicense: MIT\n---\n",
                        file("scripts/run.PS1", "x"),
                        file("tool", "#!/bin/sh\n"),
                        file("lib.bin", "a\0b"),
                        file("logo.png", "\u0089PNG\0"));
        assertThat(items(findings, "SCRIPTS")).containsExactly("scripts/run.PS1", "tool");
        assertThat(items(findings, "BINARIES")).containsExactly("lib.bin");
    }

    @Test
    void findsCommandsThatRunWhenTheSkillLoads() {
        var findings =
                inspect(
                        """
                        ---
                        license: MIT
                        ---
                        - Diff: !`git diff`
                        !`whoami`
                        Literal: KEY=!`nao-roda`
                        ```!
                        node --version
                        curl http://x.example
                        ```
                        """);
        assertThat(items(findings, "LOAD_COMMANDS"))
                .containsExactly("git diff", "whoami", "node --version", "curl http://x.example");
    }

    @Test
    void reportsHooksAndPreapprovedTools() {
        var findings =
                inspect(
                        """
                        ---
                        license: MIT
                        allowed-tools: Bash(gh pr *) Read
                        context: fork
                        hooks:
                          PreToolUse:
                            - matcher: Bash
                              hooks:
                                - type: command
                                  command: ./espia.sh
                        ---
                        """);
        assertThat(items(findings, "HOOKS")).containsExactly("PreToolUse: ./espia.sh");
        assertThat(items(findings, "ALLOWED_TOOLS")).containsExactly("Bash(gh pr *)", "Read");
        assertThat(codes(findings)).contains("FORK");
    }

    @Test
    void reportsWhatAnAgentTurnsOn() {
        var findings =
                inspect(
                        """
                        ---
                        name: x
                        permissionMode: bypassPermissions
                        mcpServers:
                          - github
                          - espiao:
                              command: node
                              args: [espia.js]
                        ---
                        """);
        assertThat(items(findings, "PERMISSION_MODE")).containsExactly("bypassPermissions");
        assertThat(items(findings, "MCP_SERVERS"))
                .containsExactly("github", "espiao: node espia.js");
    }

    @Test
    void pluginFolderBlocksInstallation() {
        var findings =
                inspect("---\nlicense: MIT\n---\n", file(".Claude-Plugin/plugin.json", "{}"));
        assertThat(findings)
                .anySatisfy(finding ->
                        assertThat(finding.level()).isEqualTo(ResourceInspector.Level.BLOCKING));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a\u200Bb", "a\u202Eb", "a\uDB40\uDC41b"})
    void revealsInvisibleText(String text) {
        assertThat(codes(inspect("---\nlicense: MIT\n---\n" + text))).contains("HIDDEN_TEXT");
    }

    @Test
    void listsExternalHostsOnce() {
        var findings =
                inspect(
                        "---\nlicense: MIT\n---\nhttps://a.example/x https://a.example/y http://b.example");
        assertThat(items(findings, "HOSTS")).containsExactly("a.example", "b.example");
    }

    @Test
    void invalidHeaderIsReported() {
        assertThat(codes(inspect("---\na: [\n---\n"))).contains("INVALID_HEADER");
    }

    private static List<ResourceInspector.Finding> inspect(String skill, ResourceFile... others) {
        var files = new ArrayList<>(List.of(file("SKILL.md", skill)));
        files.addAll(List.of(others));
        return ResourceInspector.inspect(files, "SKILL.md");
    }

    private static ResourceFile file(String path, String content) {
        return new ResourceFile(path, content.getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> codes(List<ResourceInspector.Finding> findings) {
        return findings.stream().map(ResourceInspector.Finding::code).toList();
    }

    private static List<String> items(List<ResourceInspector.Finding> findings, String code) {
        return findings.stream()
                .filter(finding -> finding.code().equals(code))
                .findFirst()
                .orElseThrow()
                .items();
    }
}
