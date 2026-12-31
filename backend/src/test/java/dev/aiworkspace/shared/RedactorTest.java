package dev.aiworkspace.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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

    /** Conteúdo hostil não pode prender o serviço. */
    @Test
    void analyzesHostileTextQuickly() {
        for (var unit : List.of("a", "a-", "token=", "token ", " ", "a:", "Bearer ", "\"")) {
            var text = unit.repeat(200_000);
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                    java.time.Duration.ofSeconds(5),
                    () -> {
                        Redactor.redact(text);
                        Redactor.secretLines(text);
                        Redactor.isSensitiveName(text);
                    },
                    unit);
        }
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
