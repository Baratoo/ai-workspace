package dev.aiworkspace.git;

import static dev.aiworkspace.TestFiles.write;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.JsonNode;

class GitApiTest extends GitTest {

    @Test
    void reportsBranchAndPendingChanges() throws Exception {
        assertThat(status(repository).toString())
                .contains("\"state\":\"OK\"", "\"branch\":\"principal\"", "\"changes\":0");

        write(repository.resolve("a.txt"), "dois diferente\n");
        write(repository.resolve("nova pasta/b.txt"), "x");
        write(repository.resolve("acentuação.txt"), "x");
        git("add", "acentuação.txt");

        assertThat(status(repository).get("changes").asInt()).isEqualTo(3);
    }

    @Test
    void reportsDetachedHeadAndRepositoryWithoutCommits() throws Exception {
        git("checkout", "--detach");
        var detached = status(repository);
        assertThat(detached.get("branch").isNull()).isTrue();
        assertThat(detached.get("commit").asString()).hasSize(40);

        var empty = Files.createDirectory(base.resolve("vazio"));
        run(empty, "init", "-b", "inicio");
        assertThat(status(empty).toString())
                .contains("\"branch\":\"inicio\"", "\"commit\":null", "\"state\":\"OK\"");
    }

    @Test
    void doesNotChangeTheRepository() throws Exception {
        write(repository.resolve("a.txt"), "um\n"); // data nova, mesmo conteúdo
        var index = repository.resolve(".git/index");
        var before = Files.readAllBytes(index);
        assertThat(status(repository).get("changes").asInt()).isZero();
        assertThat(Files.readAllBytes(index)).isEqualTo(before);
    }

    @Test
    void folderOutsideAnyRepositoryIsNotAnError() throws Exception {
        assertThat(state(Files.createDirectory(base.resolve("solta")))).isEqualTo("NOT_REPOSITORY");
    }

    @Test
    void neverLooksAboveTheAuthorizedFolder() throws Exception {
        var inside = Files.createDirectory(repository.resolve("modulo"));
        assertThat(state(inside)).isEqualTo("NOT_REPOSITORY");
    }

    @Test
    void countsOnlyTheSubprojectWhenTheRepositoryIsAuthorized() throws Exception {
        write(repository.resolve("modulo/m.txt"), "x");
        write(repository.resolve("fora.txt"), "x");
        var directory =
                body(post("/api/authorized-directories", Map.of("path", repository.toString())))
                        .get("id")
                        .asString();
        var added =
                post(
                        "/api/authorized-directories/" + directory + "/projects",
                        Map.of("paths", List.of("modulo")));
        var status = get("/api/projects/" + body(added).get(0).get("id").asString() + "/git");
        assertThat(status.get("branch").asString()).isEqualTo("principal");
        assertThat(status.get("changes").asInt()).isEqualTo(1);
    }

    // Repositórios hostis: "attack" é o programa que só pode rodar no controle.

    @Test
    void doesNotRunFsmonitor() throws Exception {
        git("config", "core.fsmonitor", attack());
        assertHarmless(0);
    }

    @Test
    void doesNotRunCleanFilter() throws Exception {
        write(repository.resolve(".gitattributes"), "*.txt filter=mal\n");
        git("config", "filter.mal.clean", attack());
        git("config", "filter.mal.required", "true");
        write(repository.resolve("a.txt"), "ab\n"); // mesmo tamanho: só assim o filtro é chamado
        assertHarmless(2);
    }

    @Test
    void doesNotRunProcessFilterWithUnusualName() throws Exception {
        write(repository.resolve(".gitattributes"), "*.txt filter=a=b.c\n");
        git("config", "filter.a=b.c.process", attack());
        write(repository.resolve("a.txt"), "ab\n"); // mesmo tamanho: só assim o filtro é chamado
        assertHarmless(2);
    }

    /** Lido como UTF-8, o nome vira outro, e o filtro anulado não seria o que o Git executa. */
    @Test
    void refusesFilterWithUnreadableName() throws Exception {
        var latin = java.nio.charset.StandardCharsets.ISO_8859_1;
        Files.write(repository.resolve(".gitattributes"), "* filter=\u00ff\n".getBytes(latin));
        var config = repository.resolve(".git/config");
        var hostile =
                Files.readString(config) + "[filter \"\u00ff\"]\n\tclean = \"" + attack() + "\"\n";
        Files.write(config, hostile.getBytes(latin));
        write(repository.resolve("a.txt"), "ab\n");
        assertRefusedAttack();
    }

    /** O Git mantém o espaço do nome; tirá-lo levaria a inspecionar outra pasta. */
    @Test
    void readsTheSameCommonDirectoryAsGit() throws Exception {
        var git = repository.resolve(".git");
        var copy = base.resolve("comum");
        FileSystemUtils.copyRecursively(git, copy);
        FileSystemUtils.copyRecursively(copy, git.resolve("x"));
        FileSystemUtils.copyRecursively(copy, git.resolve(" x"));
        write(repository.resolve(".gitattributes"), "* filter=mal\n");
        write(
                git.resolve(" x/config"),
                Files.readString(git.resolve("config"))
                        + "[filter \"mal\"]\n\tclean = \""
                        + attack()
                        + "\"\n");
        write(git.resolve("commondir"), " x\n");
        write(repository.resolve("a.txt"), "ab\n");

        Files.deleteIfExists(marker());
        execute(repository, "status");
        assertThat(marker()).as("controle").exists();
        Files.delete(marker());
        status(repository);
        assertThat(marker()).doesNotExist();
    }

    @Test
    void doesNotRunFiltersOfWorktreeConfiguration() throws Exception {
        write(repository.resolve(".gitattributes"), "*.txt filter=mal\n");
        git("config", "extensions.worktreeConfig", "true");
        git("config", "--worktree", "filter.mal.clean", attack());
        write(repository.resolve("a.txt"), "ab\n"); // mesmo tamanho: só assim o filtro é chamado
        assertHarmless(2);
    }

    @Test
    void doesNotRunHooks() throws Exception {
        var hook =
                write(repository.resolve(".git/hooks/post-index-change"), "#!/bin/sh\n" + attack());
        hook.toFile().setExecutable(true);
        write(repository.resolve("a.txt"), "um\n");
        assertHarmless(0);
    }

    @Test
    void doesNotEnterSubmodules() throws Exception {
        var origin = Files.createDirectory(base.resolve("origem"));
        run(origin, "init");
        write(origin.resolve("s.txt"), "x");
        run(origin, "add", ".");
        run(origin, "-c", "user.name=t", "-c", "user.email=t@example.com", "commit", "-m", "s");
        git("-c", "protocol.file.allow=always", "submodule", "add", origin.toString(), "sub");
        commit();
        run(repository.resolve("sub"), "config", "core.fsmonitor", attack());
        assertHarmless(0);
    }

    @Test
    void refusesIncludedConfiguration() throws Exception {
        var included = write(repository.resolve(".git/extra"), "[core]\n\tfsmonitor = " + attack());
        git("config", "include.path", included.toString().replace('\\', '/'));
        marker().toFile().delete();
        assertThat(state(repository)).isEqualTo("REFUSED");
        assertThat(marker()).doesNotExist();
    }

    @Test
    void refusesNetworkPathsInGitFiles() throws Exception {
        git("config", "core.excludesFile", "//servidor.invalid/x");
        assertThat(state(repository)).isEqualTo("REFUSED");

        var pointer = Files.createDirectory(base.resolve("ponteiro"));
        write(pointer.resolve(".git"), "gitdir: //servidor.invalid/repo/.git\n");
        assertThat(state(pointer)).isEqualTo("REFUSED");

        var alternates = Files.createDirectory(base.resolve("alternativo"));
        run(alternates, "init");
        for (var line :
                List.of(
                        "\\\\servidor.invalid\\x\n",
                        "\"\\057\\057servidor.invalid/x\"\n",
                        "# comentário\n".repeat(6_000) + "//servidor.invalid/x\n",
                        base.resolve("outro").toString())) {
            write(alternates.resolve(".git/objects/info/alternates"), line);
            assertThat(state(alternates)).isEqualTo("REFUSED");
        }
    }

    @Test
    void refusesRepositoryStoredOutsideTheAuthorizedFolder() throws Exception {
        git("worktree", "add", base.resolve("copia").toString());
        assertThat(state(base.resolve("copia"))).isEqualTo("REFUSED");
    }

    private void assertRefusedAttack() throws Exception {
        Files.deleteIfExists(marker());
        execute(repository, "status");
        assertThat(marker()).as("controle").exists();
        Files.delete(marker());
        assertThat(state(repository)).isEqualTo("REFUSED");
        assertThat(marker()).doesNotExist();
    }

    /** Controle: com o Git comum o ataque funciona; pelo aplicativo, não. */
    private void assertHarmless(int changes) throws Exception {
        Files.deleteIfExists(marker());
        var control = execute(repository, "status"); // pode falhar: o ataque não é um filtro válido
        assertThat(marker()).as("o ataque precisa funcionar no Git comum: " + control).exists();
        Files.delete(marker());
        if (Files.exists(repository.resolve("a.txt"))) {
            Files.setLastModifiedTime(
                    repository.resolve("a.txt"),
                    java.nio.file.attribute.FileTime.fromMillis(1_000_000_000_000L));
        }

        var status = status(repository);

        assertThat(marker()).doesNotExist();
        assertThat(status.get("state").asString()).isEqualTo("OK");
        assertThat(status.get("changes").asInt()).isEqualTo(changes);
    }

    private String state(Path folder) throws Exception {
        return status(folder).get("state").asString();
    }

    private JsonNode status(Path folder) throws Exception {
        return get("/api/projects/" + addProject(folder) + "/git");
    }
}
