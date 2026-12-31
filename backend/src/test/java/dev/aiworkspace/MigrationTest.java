package dev.aiworkspace;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Banco criado pela versão 0.0.1 precisa sobreviver à atualização. */
class MigrationTest {

    @TempDir Path temp;

    @Test
    void keepsDirectoriesAuthorizedInFirstVersion() {
        var dataSource = new DriverManagerDataSource("jdbc:sqlite:" + temp.resolve("antigo.db"));
        Flyway.configure().dataSource(dataSource).target("1").load().migrate();
        var jdbc = JdbcClient.create(dataSource);
        jdbc.sql("INSERT INTO authorized_directory VALUES ('a', 'E:\\Projetos', '2026-12-31')")
                .update();

        Flyway.configure().dataSource(dataSource).load().migrate();

        assertThat(
                        jdbc.sql("SELECT path || '|' || kind FROM authorized_directory")
                                .query(String.class)
                                .single())
                .isEqualTo("E:\\Projetos|COLLECTION");
    }
}
