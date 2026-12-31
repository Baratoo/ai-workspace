package dev.aiworkspace.claude;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RedactorTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "curl -H 'Authorization: Bearer SEGREDO123'",
                "tool --api-key SEGREDO123 --verbose",
                "tool --token=SEGREDO123",
                "PASSWORD=SEGREDO123 run",
                "PASSWORD=\"SEGREDO123 com espaço\" run",
                "{\"client_secret\": \"SEGREDO123\"}",
                "git clone https://user:SEGREDO123@example.com/x",
                "echo ghp_SEGREDO123abcdef",
                "echo sk-ant-SEGREDO123abcdef",
                "echo aB3dE5fG7hJ9kL1mN3pQ5rS7tU9vSEGREDO123"
            })
    void hidesCredentials(String text) {
        assertThat(Redactor.redact(text)).doesNotContain("SEGREDO123").contains("•••");
    }

    @Test
    void keepsOrdinaryCommandsReadable() {
        for (var text :
                new String[] {
                    "node scripts/check.mjs --fix",
                    "Bash(git commit *)",
                    "claude-opus-5-6",
                    "https://example.com/mcp"
                }) {
            assertThat(Redactor.redact(text)).isEqualTo(text);
        }
    }

    @Test
    void recognizesSensitiveNames() {
        assertThat(Redactor.isSensitiveName("GITHUB_TOKEN")).isTrue();
        assertThat(Redactor.isSensitiveName("apiKeyHelper")).isTrue();
        assertThat(Redactor.isSensitiveName("model")).isFalse();
    }
}
