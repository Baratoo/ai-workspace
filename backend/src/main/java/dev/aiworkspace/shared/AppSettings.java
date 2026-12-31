package dev.aiworkspace.shared;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Escolhas do usuário sobre o próprio aplicativo. */
@Repository
public class AppSettings {

    private final JdbcClient jdbc;

    AppSettings(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> find(String name) {
        return jdbc.sql("SELECT value FROM app_setting WHERE name = ?")
                .param(name)
                .query(String.class)
                .optional();
    }

    public void save(String name, String value) {
        jdbc.sql(
                        "INSERT INTO app_setting (name, value) VALUES (?, ?)"
                                + " ON CONFLICT (name) DO UPDATE SET value = excluded.value")
                .params(name, value)
                .update();
    }

    public void delete(String name) {
        jdbc.sql("DELETE FROM app_setting WHERE name = ?").param(name).update();
    }
}
