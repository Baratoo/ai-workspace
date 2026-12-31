package dev.aiworkspace.resource;

import dev.aiworkspace.change.FileChange;
import dev.aiworkspace.change.WideningCheck;
import dev.aiworkspace.claude.FrontMatter;
import dev.aiworkspace.config.SettingsService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Skill, comando ou subagent que passa a aprovar mais ferramentas, usar um modo mais permissivo ou
 * rodar comandos novos sozinho.
 */
@Component
class ResourceWidening implements WideningCheck {

    private static final Pattern ENTRY =
            Pattern.compile(
                    "(?i)(\\.claude/)?(skills/[^/]+/SKILL\\.md|commands/.+\\.md|(agents)/.+\\.md)");

    @Override
    public boolean widens(FileChange change) {
        var path = ENTRY.matcher(change.path());
        if (change.after() == null || !path.matches()) {
            return false;
        }
        var old = header(change.before());
        var now = header(change.after());
        if (grows(ResourceInspector.hooks(old), ResourceInspector.hooks(now))) {
            return true;
        }
        return path.group(3) == null
                ? grows(ResourceInspector.tools(old), ResourceInspector.tools(now))
                : SettingsService.modeLevel(now.text("permissionMode"))
                                > SettingsService.modeLevel(old.text("permissionMode"))
                        || grows(ResourceInspector.servers(old), ResourceInspector.servers(now));
    }

    private static boolean grows(List<String> before, List<String> after) {
        return !before.containsAll(after);
    }

    private static FrontMatter header(byte[] content) {
        return FrontMatter.parse(
                content == null ? "" : new String(content, StandardCharsets.UTF_8));
    }
}
