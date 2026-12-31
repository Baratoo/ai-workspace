package dev.aiworkspace.claude;

import static dev.aiworkspace.claude.InventoryItem.Status.ACTIVE;
import static dev.aiworkspace.claude.InventoryItem.Status.COMBINED;
import static dev.aiworkspace.claude.InventoryItem.Status.IGNORED;
import static dev.aiworkspace.claude.InventoryItem.Status.OVERRIDDEN;
import static dev.aiworkspace.claude.InventoryItem.Status.UNVERIFIED;
import static dev.aiworkspace.claude.Scope.LOCAL;
import static dev.aiworkspace.claude.Scope.MANAGED;
import static dev.aiworkspace.claude.Scope.PROJECT;
import static dev.aiworkspace.claude.Scope.USER;
import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.claude.InventoryItem.Kind;
import dev.aiworkspace.claude.InventoryItem.Status;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Cada regra aqui tem fonte em docs/RESEARCH.md. */
class PrecedenceTest {

    private final SettingsKeys keys = new SettingsKeys();

    @Test
    void settingsManagedBeatsLocalBeatsProjectBeatsUser() {
        assertThat(settings("model", MANAGED, LOCAL, PROJECT, USER))
                .isEqualTo(
                        Map.of(
                                MANAGED,
                                ACTIVE,
                                LOCAL,
                                OVERRIDDEN,
                                PROJECT,
                                OVERRIDDEN,
                                USER,
                                OVERRIDDEN));
        assertThat(settings("model", LOCAL, PROJECT))
                .isEqualTo(Map.of(LOCAL, ACTIVE, PROJECT, OVERRIDDEN));
        assertThat(settings("model", PROJECT, USER))
                .isEqualTo(Map.of(PROJECT, ACTIVE, USER, OVERRIDDEN));
    }

    @Test
    void listsMergeAcrossScopes() {
        assertThat(settings("permissions.allow", PROJECT, USER))
                .isEqualTo(Map.of(PROJECT, COMBINED, USER, COMBINED));
    }

    @Test
    void keyOutsideItsScopeIsIgnored() {
        assertThat(settings("allowManagedHooksOnly", PROJECT)).isEqualTo(Map.of(PROJECT, IGNORED));
        assertThat(settings("autoMode.classifyAllShell", PROJECT, USER))
                .isEqualTo(Map.of(PROJECT, IGNORED, USER, ACTIVE));
    }

    @Test
    void doesNotGuessSpecialOrUnknownKeys() {
        assertThat(settings("fallbackModel", PROJECT, USER))
                .isEqualTo(Map.of(PROJECT, UNVERIFIED, USER, UNVERIFIED));
        assertThat(settings("chaveNova", PROJECT)).isEqualTo(Map.of(PROJECT, UNVERIFIED));
    }

    @Test
    void personalSkillBeatsProjectButProjectAgentBeatsPersonal() {
        assertThat(winners(Precedence.SKILLS, PROJECT, USER))
                .isEqualTo(Map.of(USER, ACTIVE, PROJECT, OVERRIDDEN));
        assertThat(winners(Precedence.AGENTS, PROJECT, USER))
                .isEqualTo(Map.of(PROJECT, ACTIVE, USER, OVERRIDDEN));
        assertThat(winners(Precedence.SKILLS, MANAGED, USER))
                .isEqualTo(Map.of(MANAGED, ACTIVE, USER, OVERRIDDEN));
    }

    @Test
    void localMcpBeatsProjectBeatsUser() {
        assertThat(winners(Precedence.MCP, USER, PROJECT, LOCAL))
                .isEqualTo(Map.of(LOCAL, ACTIVE, PROJECT, OVERRIDDEN, USER, OVERRIDDEN));
    }

    private Map<Scope, Status> settings(String name, Scope... scopes) {
        return statuses(Precedence.settings(items(name, scopes), keys::find));
    }

    private static Map<Scope, Status> winners(List<Scope> order, Scope... scopes) {
        return statuses(Precedence.winnerPerName(items("x", scopes), order));
    }

    private static List<InventoryItem> items(String name, Scope... scopes) {
        return Stream.of(scopes)
                .map(scope ->
                        new InventoryItem(Kind.SETTING, name, scope, "", ACTIVE, List.of(), null))
                .toList();
    }

    private static Map<Scope, Status> statuses(List<InventoryItem> items) {
        return items.stream()
                .collect(Collectors.toMap(InventoryItem::scope, InventoryItem::status));
    }
}
