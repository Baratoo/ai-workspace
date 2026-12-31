package dev.aiworkspace.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class FrontMatterEditorTest {

    private static final String TEXT =
            """
            ---
            # comentário do autor
            name: deploy
            description: >
              Texto em
              várias linhas

            futuro: {a: 1}
            tools:
            - Read
            - Edit
            ---
            # Corpo
            ---
            fim
            """;

    @Test
    void replacesOnlyTheField() {
        assertThat(FrontMatterEditor.set(TEXT, "description", "Nova: descrição"))
                .isEqualTo(
                        TEXT.replace(
                                "description: >\n  Texto em\n  várias linhas\n",
                                "description: 'Nova: descrição'\n"));
        assertThat(FrontMatterEditor.set(TEXT, "tools", List.of("Bash(git *)")))
                .contains("futuro: {a: 1}\ntools:\n  - Bash(git *)\n---\n# Corpo");
    }

    @Test
    void addsAndRemovesFields() {
        assertThat(FrontMatterEditor.set(TEXT, "model", "opus"))
                .contains("- Edit\nmodel: opus\n---");
        assertThat(FrontMatterEditor.set(TEXT, "tools", null))
                .contains("futuro: {a: 1}\n---\n# Corpo")
                .contains("# comentário do autor");
        assertThat(FrontMatterEditor.set("corpo\n", "name", "x"))
                .isEqualTo("---\nname: x\n---\ncorpo\n");
        assertThat(FrontMatterEditor.set("corpo\n", "name", null)).isEqualTo("corpo\n");
    }

    @Test
    void refusesWhatItCannotEditSafely() {
        assertThatThrownBy(() -> FrontMatterEditor.set("---\na: [\n---\n", "b", "x"))
                .hasMessageContaining("INVALID_HEADER");
        assertThatThrownBy(() -> FrontMatterEditor.set("---\n{a: 1}\n---\n", "a", "x"))
                .hasMessageContaining("INVALID_HEADER");
        assertThatThrownBy(() -> FrontMatterEditor.set(TEXT, "x: y\nz", "x"))
                .hasMessageContaining("INVALID_HEADER");
    }
}
