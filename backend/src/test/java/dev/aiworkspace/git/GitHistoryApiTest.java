package dev.aiworkspace.git;

import static dev.aiworkspace.TestFiles.write;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class GitHistoryApiTest extends GitTest {

    private String api;

    @BeforeEach
    void addRepository() throws Exception {
        api = "/api/projects/" + addProject(repository) + "/git";
    }

    @Test
    void showsHistoryFilesAndDifferences() throws Exception {
        write(repository.resolve("a.txt"), "dois\n");
        write(repository.resolve("pasta com espaço/acentuação.txt"), "x\n");
        git("add", ".");
        commit("feat: muda\n\nCorpo da\nmensagem");
        git("mv", "a.txt", "b.txt");
        commit("renomeia");

        var log = get(api + "/log");
        assertThat(log).hasSize(3);
        assertThat(log.get(1).get("subject").asString()).isEqualTo("feat: muda");
        assertThat(log.get(1).get("body").asString()).isEqualTo("Corpo da\nmensagem");
        assertThat(log.get(1).get("author").asString()).isEqualTo("Ana");
        assertThat(get(api + "/log?skip=1&limit=1")).hasSize(1);
        assertThat(get(api + "/log?path=pasta%20com%20espa%C3%A7o")).hasSize(1);

        var commit = get(api + "/commit?hash=" + hash(log, 1));
        assertThat(commit.get("files").toString())
                .contains("\"change\":\"MODIFIED\",\"path\":\"a.txt\"")
                .contains("\"change\":\"ADDED\",\"path\":\"pasta com espaço/acentuação.txt\"");
        assertThat(get(api + "/commit?hash=" + hash(log, 0)).at("/files/0").toString())
                .isEqualTo("{\"change\":\"RENAMED\",\"path\":\"b.txt\",\"oldPath\":\"a.txt\"}");
        assertThat(get(api + "/commit?hash=" + hash(log, 2)).get("files")).hasSize(1); // primeiro

        var versions = get(api + "/file?path=a.txt&from=" + hash(log, 2) + "&to=" + hash(log, 1));
        assertThat(versions.toString())
                .isEqualTo("{\"before\":\"um\\n\",\"after\":\"dois\\n\",\"readable\":true}");
        assertThat(get(api + "/compare?from=" + hash(log, 2) + "&to=" + hash(log, 0))).hasSize(3);
    }

    @Test
    void showsPendingChangesByKind() throws Exception {
        write(repository.resolve("apagar.txt"), "x");
        write(repository.resolve("mudar com espaço.txt"), "x");
        git("add", ".");
        commit();
        Files.delete(repository.resolve("apagar.txt"));
        write(repository.resolve("mudar com espaço.txt"), "outro");
        write(repository.resolve("novo.txt"), "x");
        write(repository.resolve("preparado.txt"), "x");
        git("add", "preparado.txt");

        var status = get(api);
        assertThat(
                        status.get("files")
                                .valueStream()
                                .map(file ->
                                        file.get("kind").asString()
                                                + " "
                                                + file.get("path").asString()
                                                + " "
                                                + file.get("staged").asBoolean()))
                .containsExactly(
                        "ADDED preparado.txt true",
                        "MODIFIED mudar com espaço.txt false",
                        "DELETED apagar.txt false",
                        "UNTRACKED novo.txt false");
        var head = status.get("commit").asString();
        assertThat(get(api + "/file?path=mudar%20com%20espa%C3%A7o.txt&from=" + head).toString())
                .contains("\"before\":\"x\",\"after\":\"outro\"");
    }

    @Test
    void showsBranchesRemotesAndUnpushedCommitsWithoutTheNetwork() throws Exception {
        var remote = Files.createDirectory(base.resolve("remoto.git"));
        run(remote, "init", "--bare");
        git("remote", "add", "origin", remote.toString().replace('\\', '/'));
        git("push", "-u", "origin", "principal");
        git("remote", "add", "conta", "https://user:segredo123@github.com/dona/repo.git");
        git("branch", "outra");
        write(repository.resolve("a.txt"), "local\n");
        git("add", ".");
        commit("não enviado");

        var status = get(api);
        assertThat(status.get("upstream").asString()).isEqualTo("origin/principal");
        assertThat(status.get("ahead").asInt()).isEqualTo(1);
        assertThat(status.get("behind").asInt()).isZero();

        var overview = get(api + "/overview");
        assertThat(overview.get("unpushed")).hasSize(1);
        assertThat(overview.at("/unpushed/0/subject").asString()).isEqualTo("não enviado");
        assertThat(
                        overview.get("branches")
                                .valueStream()
                                .map(branch -> branch.get("name").asString()))
                .containsExactlyInAnyOrder("principal", "outra", "origin/principal");
        assertThat(overview.toString())
                .contains("https://github.com/dona/repo.git")
                .doesNotContain("segredo123");
        assertThat(get(api + "/log?branch=outra")).hasSize(1);
    }

    @Test
    void emptyRepositoryHasNoHistory() throws Exception {
        var empty = Files.createDirectory(base.resolve("vazio"));
        run(empty, "init");
        assertThat(get("/api/projects/" + addProject(empty) + "/git/log")).isEmpty();
    }

    @Test
    void hidesSecretsOfConfigurationFilesButNotOfOthers() throws Exception {
        write(
                repository.resolve(".mcp.json"),
                "{\"mcpServers\":{\"x\":{\"env\":{\"T\":\"SEGREDO9\"}}}}");
        write(repository.resolve("b.json"), "{\"env\":{\"T\":\"visível\"}}");
        git("add", ".");
        commit();
        var head = get(api).get("commit").asString();
        assertThat(get(api + "/file?path=.mcp.json&to=" + head).toString())
                .doesNotContain("SEGREDO9");
        write(repository.resolve(".claude/settings.local.json"), "{\"env\":{\"T\":\"SEGREDO9\"}}");
        for (var name :
                List.of(
                        ".claude/settings.local.json",
                        ".claude%5Csettings.local.json",
                        ".claude//settings.local.json",
                        "./.claude/./settings.local.json",
                        ".claude/settings.local.JSON",
                        ".MCP.json",
                        ".claude/SETTIN~1.JSO")) {
            assertThat(send(request(api + "/file?path=" + name)).body())
                    .as(name)
                    .doesNotContain("SEGREDO9");
        }
        assertThat(get(api + "/file?path=b.json&to=" + head).toString()).contains("visível");
    }

    @Test
    void survivesStrangeDatesAndSeparatorsInCommits() throws Exception {
        var tree = execute(repository, "rev-parse", "HEAD^{tree}").output().strip();
        var file =
                write(
                        base.resolve("commit"),
                        "tree "
                                + tree
                                + "\nauthor Ana <t@example.com> 1700000000 -7000\ncommitter Ana"
                                + " <t@example.com> 1700000000 -7000\n\nassunto\n\n"
                                + "\u001eforjado\u001f\u001fOutro\u001fx\u001f1\u001fx\u001fx\u001f\n@\n");
        var hash =
                execute(
                                repository,
                                "hash-object",
                                "-t",
                                "commit",
                                "-w",
                                "--literally",
                                file.toString())
                        .output()
                        .strip();
        git("reset", "--soft", hash);
        var log = get(api + "/log");
        assertThat(log).hasSize(1);
        assertThat(log.get(0).get("author").asString()).isEqualTo("Ana");
        assertThat(log.get(0).get("date").asString()).startsWith("2023-11-14");
        assertThat(get(api + "/commit?hash=" + hash).get("files")).hasSize(1);
        assertThat(get("/api/timeline?code=true&projectId=" + api.split("/")[3]).get("problems"))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/commit?hash=--output%3Dx",
                "/commit?hash=HEAD",
                "/compare?from=HEAD&to=HEAD~1",
                "/file?path=a.txt&from=HEAD",
                "/log?branch=--all",
                "/log?branch=HEAD",
                "/log?path=../../x",
                "/log?path=C:/Windows",
                "/file?path=../../segredo.txt",
                "/file?path=.git/config",
                "/file?path=pasta/.GIT/config",
                "/file?path=a.txt&oldPath=.git/config"
            })
    void refusesInputThatCouldBecomeAnOptionOrLeaveTheRepository(String route) throws Exception {
        write(base.resolve("segredo.txt"), "segredo");
        var response = send(request(api + route));
        assertThat(response.statusCode()).as(response.body()).isBetween(400, 499);
        assertThat(Files.exists(repository.resolve("x"))).isFalse();
    }

    // Repositórios hostis
    // --------------------------------------------------------------------------

    @Test
    void doesNotRunTextconvNorDiffCommand() throws Exception {
        write(repository.resolve(".gitattributes"), "*.txt diff=mal\n");
        write(repository.resolve("a.txt"), "dois\n");
        git("add", ".");
        commit();
        git("config", "diff.mal.textconv", attack());
        proveAttack("log", "-p", "--textconv");
        assertHarmless();

        git("config", "--unset", "diff.mal.textconv");
        git("config", "diff.mal.command", attack());
        proveAttack("log", "-p", "--ext-diff");
        assertHarmless();
    }

    @Test
    void doesNotRunExternalDiff() throws Exception {
        write(repository.resolve("a.txt"), "dois\n");
        git("config", "diff.external", attack());
        proveAttack("diff");
        assertHarmless();
    }

    @Test
    void doesNotVerifySignatures() throws Exception {
        // Commit com assinatura falsa: verificar chamaria o programa configurado.
        var tree = execute(repository, "write-tree").output().strip();
        var raw =
                "tree "
                        + tree
                        + "\nauthor A <a@x> 1700000000 +0000\ncommitter A <a@x> 1700000000 +0000\n"
                        + "gpgsig -----BEGIN PGP SIGNATURE-----\n \n x\n -----END PGP SIGNATURE-----\n\nassinado\n";
        write(base.resolve("commit.txt"), raw);
        var hash =
                execute(
                                repository,
                                "hash-object",
                                "-t",
                                "commit",
                                "-w",
                                base.resolve("commit.txt").toString())
                        .output()
                        .strip();
        git("update-ref", "HEAD", hash);
        var program = write(base.resolve("gpg.sh"), "#!/bin/sh\n" + attack());
        program.toFile().setExecutable(true);
        git("config", "gpg.program", program.toString().replace('\\', '/'));
        git("config", "log.showSignature", "true");
        proveAttack("log");
        assertHarmless();
    }

    @Test
    void doesNotFetchMissingObjects() throws Exception {
        git("config", "protocol.ext.allow", "always");
        git(
                "config",
                "remote.mal.url",
                "ext::sh -c " + attack().replace(" #", "").replace(" ", "% "));
        git("config", "remote.mal.promisor", "true");
        git("config", "remote.mal.fetch", "+refs/heads/*:refs/remotes/mal/*");
        git("config", "extensions.partialClone", "mal");
        git("config", "core.repositoryFormatVersion", "1");
        // Falta o conteúdo de a.txt: ler o arquivo levaria o Git a buscá-lo no "remoto".
        var blob = execute(repository, "rev-parse", "HEAD:a.txt").output().strip();
        var object =
                repository.resolve(
                        ".git/objects/" + blob.substring(0, 2) + "/" + blob.substring(2));
        object.toFile().setWritable(true);
        Files.delete(object);
        proveAttack("cat-file", "-p", "HEAD:a.txt");
        assertHarmless();
    }

    /** Com o Git comum o ataque funciona; se não funcionar, o teste não prova nada. */
    private void proveAttack(String... arguments) throws Exception {
        Files.deleteIfExists(marker());
        var control = execute(repository, arguments);
        assertThat(marker()).as("o ataque precisa funcionar no Git comum: " + control).exists();
        Files.delete(marker());
    }

    private void assertHarmless() throws Exception {
        var head = get(api).get("commit").asString();
        for (var route :
                new String[] {
                    "",
                    "/log",
                    "/overview",
                    "/commit?hash=" + head,
                    "/compare?from=" + head + "&to=" + head,
                    "/file?path=a.txt&from=" + head,
                    "/file?path=a.txt&to=" + head
                }) {
            send(request(api + route));
            assertThat(marker()).as(route).doesNotExist();
        }
    }

    private static String hash(JsonNode log, int index) {
        return log.get(index).get("hash").asString();
    }
}
