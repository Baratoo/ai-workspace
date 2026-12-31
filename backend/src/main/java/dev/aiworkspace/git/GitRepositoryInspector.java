package dev.aiworkspace.git;

import dev.aiworkspace.git.GitRunner.GitFailure;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Decide se um repositório pode ser consultado e o que precisa ser anulado.
 *
 * <p>A configuração de um repositório é conteúdo de terceiros: {@code git status} pode executar o
 * que estiver em {@code core.fsmonitor} e {@code filter.*}, e um caminho de rede faria o Windows
 * enviar credenciais a outro computador.
 */
@Component
class GitRepositoryInspector {

    private static final int MAX_SMALL_FILE = 64 * 1024;

    private final GitRunner git;

    GitRepositoryInspector(GitRunner git) {
        this.git = git;
    }

    record Safe(
            Path gitDirectory,
            Path commonDirectory,
            Path workTree,
            Map<String, String> overrides,
            Map<String, String> remotes) {}

    static final class Refused extends Exception {
        Refused(String message) {
            super(message);
        }
    }

    /** Nulo se não há repositório entre o projeto e a pasta autorizada. */
    Safe inspect(Path project, Path authorizedRoot) throws Refused, GitFailure, IOException {
        for (var folder = project;
                folder != null && folder.startsWith(authorizedRoot);
                folder = folder.getParent()) {
            var marker = folder.resolve(".git");
            if (Files.exists(marker, LinkOption.NOFOLLOW_LINKS)) {
                return inspect(marker, folder, authorizedRoot);
            }
        }
        return null;
    }

    private Safe inspect(Path marker, Path workTree, Path authorizedRoot)
            throws Refused, GitFailure, IOException {
        var gitDirectory =
                Files.isDirectory(marker, LinkOption.NOFOLLOW_LINKS)
                        ? marker
                        : pointedBy(marker, "gitdir: ", workTree);
        gitDirectory = requireInside(gitDirectory, authorizedRoot);
        var commonFile = gitDirectory.resolve("commondir");
        var common =
                Files.exists(commonFile)
                        ? requireInside(pointedBy(commonFile, "", gitDirectory), authorizedRoot)
                        : gitDirectory;
        requireNoAlternates(common.resolve("objects/info/alternates"));

        var remotes = new LinkedHashMap<String, String>();
        var overrides = new LinkedHashMap<String, String>();
        overrides.put("core.fsmonitor", "false");
        // log e diff: nada de verificar assinatura, colorir ou entrar em submódulos.
        overrides.put("log.showSignature", "false");
        overrides.put("diff.external", "");
        overrides.put("diff.submodule", "short");
        overrides.put("diff.ignoreSubmodules", "all");
        overrides.put("core.quotePath", "false");
        overrides.put("color.ui", "false");
        overrides.put("i18n.logOutputEncoding", "UTF-8");
        overrides.put("core.hooksPath", gitDirectory.resolve("aiw-sem-hooks").toString());
        for (var file :
                List.of(common.resolve("config"), gitDirectory.resolve("config.worktree"))) {
            if (Files.exists(file)) {
                for (var entry : read(List.of("--file", file.toString(), "--no-includes"))) {
                    // Um nome fora de UTF-8 não pode ser repetido para o Git, e anular outro
                    // filtro deixaria este rodar.
                    if (entry.key().indexOf('\uFFFD') >= 0) {
                        throw new Refused(
                                "A configuração do repositório tem um nome que não pode ser lido.");
                    }
                    requireHarmless(entry);
                    collectRemote(entry, remotes);
                    neutralizeFilter(entry.key(), overrides);
                }
            }
        }
        for (var entry : read(List.of("--includes"))) { // do usuário e do sistema
            neutralizeFilter(entry.key(), overrides);
        }
        return new Safe(gitDirectory, common, workTree, overrides, remotes);
    }

    /** Endereço sem usuário nem senha. */
    private static void collectRemote(Entry entry, Map<String, String> remotes) {
        var key = entry.key();
        if (key.regionMatches(true, 0, "remote.", 0, 7)
                && key.toLowerCase(Locale.ROOT).endsWith(".url")) {
            remotes.putIfAbsent(
                    key.substring(7, key.length() - 4),
                    entry.value().replaceFirst("(?i)^([a-z][a-z0-9+.-]*://)[^/@]*@", "$1"));
        }
    }

    private record Entry(String key, String value) {}

    private List<Entry> read(List<String> source) throws GitFailure, IOException {
        var arguments = new ArrayList<String>();
        arguments.add("config");
        arguments.addAll(source);
        arguments.addAll(List.of("--null", "--list"));
        var output =
                new String(
                        git.runOutsideRepository(arguments).readAllBytes(), StandardCharsets.UTF_8);
        var entries = new ArrayList<Entry>();
        for (var item : output.split("\0")) {
            if (!item.isEmpty()) {
                var line = item.indexOf('\n');
                entries.add(
                        line < 0
                                ? new Entry(item, "")
                                : new Entry(item.substring(0, line), item.substring(line + 1)));
            }
        }
        return entries;
    }

    private static void requireHarmless(Entry entry) throws Refused {
        var key = entry.key().toLowerCase(Locale.ROOT);
        if (key.startsWith("include.") || key.startsWith("includeif.")) {
            throw new Refused(
                    "A configuração do repositório inclui outros arquivos, que não são lidos.");
        }
        // Endereços remotos não são usados por status; qualquer outro caminho de rede seria aberto.
        if (!key.startsWith("remote.")
                && !key.startsWith("url.")
                && !key.startsWith("submodule.")) {
            requireLocal(entry.value());
        }
    }

    /** O Git compara o nome do filtro com maiúsculas e minúsculas; a chave é usada como veio. */
    private static void neutralizeFilter(String key, Map<String, String> overrides) {
        var lastDot = key.lastIndexOf('.');
        if (key.regionMatches(true, 0, "filter.", 0, 7) && lastDot > 6) {
            var driver = key.substring(0, lastDot);
            overrides.put(driver + ".clean", "");
            overrides.put(driver + ".smudge", "");
            overrides.put(driver + ".process", "");
            overrides.put(driver + ".required", "false");
        }
    }

    private static Path pointedBy(Path file, String prefix, Path base) throws Refused {
        // O Git só tira a quebra de linha: tirar também espaços levaria a outra pasta.
        var text = smallFile(file).replaceFirst("[\r\n]+$", "");
        if (!text.startsWith(prefix) || text.length() == prefix.length()) {
            throw new Refused("O arquivo .git tem um formato que não é reconhecido.");
        }
        var target = text.substring(prefix.length());
        requireLocal(target);
        try {
            return base.resolve(target).normalize();
        } catch (InvalidPathException e) {
            throw new Refused("O arquivo .git tem um formato que não é reconhecido.");
        }
    }

    /**
     * Objetos em outra pasta podem apontar para uma terceira, com caminhos em mais de um formato.
     * Conferir tudo o que o Git aceitaria seria frágil; recusar é certo.
     */
    private static void requireNoAlternates(Path file) throws Refused, IOException {
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) > 0) {
            throw new Refused(
                    "O repositório usa objetos guardados em outra pasta (alternates), que não são"
                            + " lidos.");
        }
    }

    private static void requireLocal(String path) throws Refused {
        var text = path.strip().replace("\"", "");
        if (text.startsWith("\\\\")
                || text.startsWith("//")
                || text.startsWith("\\/")
                || text.startsWith("/\\")) {
            throw new Refused("O repositório aponta para um local de rede.");
        }
    }

    private static Path requireInside(Path path, Path authorizedRoot) throws Refused {
        try {
            var real = path.toRealPath();
            if (real.startsWith(authorizedRoot)) {
                return real;
            }
        } catch (IOException e) {
            // Tratado abaixo: inexistente ou sem permissão.
        }
        throw new Refused("Os dados do Git deste projeto ficam fora da pasta autorizada.");
    }

    private static String smallFile(Path file) {
        if (!Files.isRegularFile(file)) {
            return "";
        }
        try (var stream = Files.newInputStream(file)) {
            return new String(stream.readNBytes(MAX_SMALL_FILE), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }
}
