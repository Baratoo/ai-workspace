package dev.aiworkspace.resource;

import dev.aiworkspace.resource.GitHubClient.TreeEntry;
import dev.aiworkspace.shared.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** De onde vêm os arquivos de uma importação: um commit do GitHub ou uma pasta local já lida. */
sealed interface ImportSource {

    /** Recursos encontrados; {@code path} é a pasta da Skill ou o arquivo, e vazio é a raiz. */
    record Candidate(String path, String name) {}

    List<Candidate> candidates();

    /** Baixa ou devolve os arquivos, com caminhos relativos ao recurso. */
    List<ResourceFile> files(String path);

    /**
     * @param folder pasta indicada no endereço
     * @param ref branch ou tag do endereço; nulo é o branch padrão
     */
    record GitHub(
            GitHubClient client,
            GitHubUrl url,
            String commit,
            String ref,
            String folder,
            ResourceKind kind,
            List<TreeEntry> tree)
            implements ImportSource {

        static final int MAX_FILES = 200;
        static final long MAX_FILE_BYTES = 1024 * 1024;
        static final long MAX_TOTAL_BYTES = 10 * 1024 * 1024;

        @Override
        public List<Candidate> candidates() {
            return kind == ResourceKind.SKILL ? skills() : documents();
        }

        /** Se a própria pasta é uma Skill, só ela; senão, todas as que estão abaixo. */
        private List<Candidate> skills() {
            var skills =
                    blobs().stream()
                            .filter(path -> lastSegment(path).equals("SKILL.md"))
                            .map(GitHub::parent)
                            .filter(path -> isInside(folder, path))
                            .map(path ->
                                    new Candidate(
                                            path,
                                            path.isEmpty() ? url.repository() : lastSegment(path)))
                            .toList();
            return folder.isEmpty()
                    ? skills
                    : skills.stream()
                            .filter(skill -> skill.path().equals(folder))
                            .findFirst()
                            .map(List::of)
                            .orElse(skills);
        }

        /** O arquivo do endereço, ou os Markdown em pastas com o nome do tipo. */
        private List<Candidate> documents() {
            return blobs().stream()
                    .filter(path -> path.endsWith(".md"))
                    .filter(path ->
                            path.equals(folder)
                                    || (isInside(folder, path)
                                            && ("/" + parent(path) + "/")
                                                    .contains("/" + kind.folder() + "/")))
                    .map(path -> new Candidate(path, lastSegment(path).replaceFirst("\\.md$", "")))
                    .toList();
        }

        private List<String> blobs() {
            return tree.stream()
                    .filter(entry -> entry.type().equals("blob"))
                    .map(TreeEntry::path)
                    .toList();
        }

        @Override
        public List<ResourceFile> files(String path) {
            var entries = entriesOf(path);
            var contents = client.download(url.owner(), url.repository(), commit, entries);
            var files = new ArrayList<ResourceFile>();
            for (var index = 0; index < entries.size(); index++) {
                files.add(
                        new ResourceFile(
                                relative(path, entries.get(index).path()), contents.get(index)));
            }
            return files;
        }

        /** Arquivos do recurso, já conferidos. Recusa tudo se um deles for perigoso. */
        List<TreeEntry> entriesOf(String path) {
            var entries =
                    tree.stream()
                            .filter(entry -> !entry.type().equals("tree"))
                            .filter(entry -> isInside(path, entry.path()))
                            .toList();
            if (entries.stream()
                    .anyMatch(entry ->
                            !entry.type().equals("blob")
                                    || entry.size() == null
                                    || !(entry.mode().equals("100644")
                                            || entry.mode().equals("100755")))) {
                throw ApiException.rejected(
                        "HAS_LINK",
                        "O recurso contém links ou submódulos e não pode ser importado.");
            }
            if (entries.size() > MAX_FILES
                    || entries.stream().anyMatch(entry -> entry.size() > MAX_FILE_BYTES)
                    || entries.stream().mapToLong(TreeEntry::size).sum() > MAX_TOTAL_BYTES) {
                throw tooLarge();
            }
            SafePaths.requireSafe(
                    entries.stream().map(entry -> relative(path, entry.path())).toList());
            return entries;
        }

        String sourceUrl(String path) {
            var base =
                    "https://github.com/"
                            + url.owner()
                            + "/"
                            + url.repository()
                            + "/tree/"
                            + commit;
            return path.isEmpty() ? base : base + "/" + path.replace(" ", "%20");
        }

        private static boolean isInside(String folder, String path) {
            return folder.isEmpty() || path.equals(folder) || path.startsWith(folder + "/");
        }

        private static String relative(String folder, String path) {
            if (path.equals(folder)) {
                return lastSegment(path);
            }
            return folder.isEmpty() ? path : path.substring(folder.length() + 1);
        }

        private static String parent(String path) {
            var slash = path.lastIndexOf('/');
            return slash < 0 ? "" : path.substring(0, slash);
        }
    }

    /** Pasta ou arquivo escolhido no seletor nativo, lido inteiro naquele momento. */
    record Local(String name, List<ResourceFile> files) implements ImportSource {

        static Local of(ResourceKind kind, String name, Map<String, byte[]> contents) {
            if (contents.size() > GitHub.MAX_FILES
                    || contents.values().stream()
                            .anyMatch(content -> content.length > GitHub.MAX_FILE_BYTES)
                    || contents.values().stream().mapToLong(content -> content.length).sum()
                            > GitHub.MAX_TOTAL_BYTES) {
                throw tooLarge();
            }
            SafePaths.requireSafe(List.copyOf(contents.keySet()));
            if (kind == ResourceKind.SKILL && !contents.containsKey("SKILL.md")) {
                throw ApiException.rejected("NO_SKILL", "A pasta não tem um arquivo SKILL.md.");
            }
            if (kind != ResourceKind.SKILL && !name.toLowerCase(Locale.ROOT).endsWith(".md")) {
                throw ApiException.rejected("INVALID_NAME", "Escolha um arquivo .md.");
            }
            return new Local(
                    name.replaceFirst("(?i)\\.md$", ""),
                    contents.entrySet().stream()
                            .map(file -> new ResourceFile(file.getKey(), file.getValue()))
                            .toList());
        }

        @Override
        public List<Candidate> candidates() {
            return List.of(new Candidate("", name));
        }

        @Override
        public List<ResourceFile> files(String path) {
            return files;
        }
    }

    static String lastSegment(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static ApiException tooLarge() {
        return ApiException.rejected(
                "TOO_LARGE",
                "O recurso passa do limite de 200 arquivos, 1 MB por arquivo ou 10 MB no total.");
    }
}
