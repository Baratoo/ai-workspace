package dev.aiworkspace.git;

import static dev.aiworkspace.TestFiles.write;
import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.BackendTest;
import dev.aiworkspace.TestFiles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/** Repositório real para testes, com um "ataque" que deixa uma marca se for executado. */
public abstract class GitTest extends BackendTest {

    @TempDir protected Path temp;
    protected Path base;
    protected Path repository;

    @BeforeEach
    void createRepository() throws Exception {
        base = temp.toRealPath();
        repository = Files.createDirectory(base.resolve("repo"));
        git("init", "-b", "principal");
        write(repository.resolve("a.txt"), "um\n");
        git("add", ".");
        commit();
    }

    protected Path marker() {
        return base.resolve("executou");
    }

    protected String attack() {
        return "touch '" + marker().toString().replace('\\', '/') + "' #";
    }

    protected void commit() throws Exception {
        commit("x");
    }

    protected void commit(String message) throws Exception {
        git("-c", "user.name=Ana", "-c", "user.email=t@example.com", "commit", "-m", message);
    }

    protected void git(String... arguments) throws Exception {
        run(repository, arguments);
    }

    protected record Result(int code, String output) {}

    /** Falha com a mensagem do Git: um preparo que não rodou não prova nada. */
    protected static void run(Path folder, String... arguments) throws Exception {
        var result = execute(folder, arguments);
        assertThat(result.code()).as(List.of(arguments) + " " + result).isZero();
    }

    protected static Result execute(Path folder, String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(TestFiles.gitExecutable().toString()));
        command.addAll(List.of(arguments));
        var process =
                new ProcessBuilder(command)
                        .directory(folder.toFile())
                        .redirectErrorStream(true)
                        .start();
        process.getOutputStream().close();
        var output = new String(process.getInputStream().readAllBytes());
        return new Result(process.waitFor(), output);
    }
}
