package dev.aiworkspace.resource;

import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.workspace.AuthorizedPathResolver;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Nomes vindos de um repositório que podem virar arquivo no Windows sem surpresa. */
final class SafePaths {

    private static final int MAX_PATH = 180;

    /** Reservados pelo Claude Code; ver docs/RESEARCH.md. */
    private static final Set<String> RESERVED = Set.of("synced", "anthropic-skills");

    private SafePaths() {}

    static void requireValidName(String name) {
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")
                || name.endsWith(".")
                || AuthorizedPathResolver.isDeviceName(name)
                || RESERVED.contains(name.toLowerCase(Locale.ROOT))) {
            throw ApiException.rejected(
                    "INVALID_NAME", "O nome desta Skill não pode ser usado como pasta.");
        }
    }

    /** Recusa a Skill inteira se um único caminho for perigoso ou ambíguo. */
    static void requireSafe(List<String> paths) {
        var seen = new HashMap<String, String>();
        for (var path : paths) {
            if (path.length() > MAX_PATH) {
                throw unsafe();
            }
            var prefix = "";
            var segments = path.split("/", -1);
            for (var index = 0; index < segments.length; index++) {
                requireSafeSegment(segments[index]);
                prefix += (index == 0 ? "" : "/") + segments[index];
                // "a" e "A" seriam o mesmo arquivo no Windows; "a" não pode ser arquivo e pasta.
                var kind = index == segments.length - 1 ? "file" : "folder:" + prefix;
                var previous = seen.put(fold(prefix), kind);
                if (previous != null && (kind.equals("file") || !previous.equals(kind))) {
                    throw unsafe();
                }
            }
        }
    }

    private static void requireSafeSegment(String segment) {
        if (segment.isEmpty()
                || segment.endsWith(".")
                || segment.endsWith(" ")
                || segment.equalsIgnoreCase(".git")
                || AuthorizedPathResolver.isDeviceName(segment)
                || segment.chars().anyMatch(c -> c < 32 || "<>:\"|?*\\".indexOf(c) >= 0)) {
            throw unsafe();
        }
    }

    private static String fold(String path) {
        return Normalizer.normalize(path, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    private static ApiException unsafe() {
        return ApiException.rejected(
                "UNSAFE_PATH",
                "A Skill tem nomes de arquivo que o Windows não aceita ou que podem sair da pasta.");
    }
}
