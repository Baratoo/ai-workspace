package dev.aiworkspace.system;

import static org.assertj.core.api.Assertions.assertThat;

import dev.aiworkspace.BackendTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class SystemStatusControllerTest extends BackendTest {

    @Autowired JdbcClient jdbc;

    @Test
    void reportsRuntimeAndMigratedDatabase() throws Exception {
        var response = send(request("/api/system/status"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"appVersion\":\"0.0.1\"", "\"schemaVersion\":\"1\"")
                .contains("\"javaVersion\":\"" + Runtime.version());
    }

    @Test
    void appliesSqliteSafetySettings() {
        assertThat(jdbc.sql("PRAGMA journal_mode").query(String.class).single()).isEqualTo("wal");
        assertThat(jdbc.sql("PRAGMA foreign_keys").query(Integer.class).single()).isEqualTo(1);
    }
}
