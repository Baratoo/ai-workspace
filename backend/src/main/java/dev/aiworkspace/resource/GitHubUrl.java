package dev.aiworkspace.resource;

import dev.aiworkspace.shared.ApiException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Endereço de um repositório público.
 *
 * @param rest o que vem depois de {@code tree/} ou {@code blob/}: branch e pasta, sem separação
 *     definida, porque um branch pode ter barra no nome
 */
record GitHubUrl(String owner, String repository, List<String> rest) {

    static GitHubUrl parse(String text) {
        try {
            var trimmed = text.strip();
            var uri =
                    URI.create(
                            trimmed.toLowerCase(Locale.ROOT).startsWith("github.com/")
                                    ? "https://" + trimmed
                                    : trimmed);
            if (!"https".equals(uri.getScheme())
                    || !"github.com".equalsIgnoreCase(uri.getAuthority())) {
                throw invalid();
            }
            var segments =
                    Stream.of(uri.getRawPath().split("/"))
                            .filter(segment -> !segment.isEmpty())
                            .map(segment ->
                                    URLDecoder.decode(
                                            segment.replace("+", "%2B"), StandardCharsets.UTF_8))
                            .toList();
            if (segments.size() < 2
                    || segments.stream()
                            .anyMatch(s ->
                                    s.equals("..")
                                            || s.equals(".")
                                            || s.contains("/")
                                            || s.contains("\\"))) {
                throw invalid();
            }
            var owner = segments.get(0);
            var repository = segments.get(1).replaceFirst("\\.git$", "");
            if (!owner.matches("[A-Za-z0-9-]{1,39}")
                    || !repository.matches("[A-Za-z0-9._-]{1,100}")
                    || repository.matches("\\.*")) {
                throw invalid();
            }
            if (segments.size() == 2) {
                return new GitHubUrl(owner, repository, List.of());
            }
            if (segments.size() < 4
                    || !(segments.get(2).equals("tree") || segments.get(2).equals("blob"))) {
                throw invalid();
            }
            return new GitHubUrl(owner, repository, segments.subList(3, segments.size()));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw invalid();
        }
    }

    private static ApiException invalid() {
        return ApiException.rejected(
                "INVALID_URL",
                "Use o endereço de um repositório, pasta ou SKILL.md em https://github.com.");
    }
}
