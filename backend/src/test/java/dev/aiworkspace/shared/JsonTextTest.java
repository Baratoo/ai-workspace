package dev.aiworkspace.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class JsonTextTest {

    private static final String FILE =
            """
            {
                "z": [1,   2],
                "desconhecida": { "b": 1e400, "a": "}{\\"" },

                "permissions": {
                    "allow": ["Read"],
                    "deny": []
                }
            }
            """;

    @Test
    void changesOnlyTheRequestedValue() {
        var result =
                JsonText.parse(FILE).set(List.of("permissions", "allow"), json("['Read','Edit']"));
        assertThat(result.text())
                .isEqualTo(
                        FILE.replace(
                                "[\"Read\"]",
                                "[\n            \"Read\",\n            \"Edit\"\n        ]"));
    }

    @Test
    void addsKeyWithTheFileIndentation() {
        assertThat(JsonText.parse(FILE).set(List.of("env", "A"), json("'1'")).text())
                .endsWith("    },\n    \"env\": {\n        \"A\": \"1\"\n    }\n}\n")
                .startsWith("{\n    \"z\": [1,   2],\n    \"desconhecida\": { \"b\": 1e400,");
        assertThat(JsonText.parse("").set(List.of("a"), json("true")).text())
                .isEqualTo("{\n  \"a\": true\n}\n");
        assertThat(JsonText.parse("{\"a\": 1}").set(List.of("b"), json("2")).text())
                .isEqualTo("{\"a\": 1, \"b\": 2}");
    }

    @Test
    void removesFirstMiddleLastAndOnlyMember() {
        var text = "{\n  \"a\": 1,\n  \"b\": 2,\n  \"c\": 3\n}";
        assertThat(JsonText.parse(text).remove(List.of("a")).text())
                .isEqualTo("{\n  \"b\": 2,\n  \"c\": 3\n}");
        assertThat(JsonText.parse(text).remove(List.of("b")).text())
                .isEqualTo("{\n  \"a\": 1,\n  \"c\": 3\n}");
        assertThat(JsonText.parse(text).remove(List.of("c")).text())
                .isEqualTo("{\n  \"a\": 1,\n  \"b\": 2\n}");
        assertThat(JsonText.parse("{ \"a\": 1 }").remove(List.of("a")).text()).isEqualTo("{}");
        assertThat(JsonText.parse(text).remove(List.of("x", "y")).text()).isEqualTo(text);
        assertThat(JsonText.parse(text).remove(List.of("a", "y")).text()).isEqualTo(text);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"{\"a\":1,\"a\":2}", "[1]", "{\"a\":}", "{} x", "// c\n{}", "{\"a\":1,}"})
    void refusesAmbiguousOrInvalidFiles(String text) {
        assertThatThrownBy(() -> JsonText.parse(text)).hasMessageContaining("INVALID_JSON");
    }

    @Test
    void masksValuesWithoutTouchingTheRest() {
        var text = "{\"env\": {\"A\": \"x\", \"B\": [\"y\"]}, \"nome\": \"z\", \"n\": 1}";
        assertThat(
                        JsonText.parse(text)
                                .mask((parent, key) -> parent.equals("env"), value -> value + "!"))
                .isEqualTo(
                        "{\"env\": {\"A\": \"•••\", \"B\": [\"•••\"]}, \"nome\": \"z!\", \"n\": 1}");
    }

    private static JsonNode json(String text) {
        return JsonMapper.shared().readTree(text.replace('\'', '"'));
    }
}
