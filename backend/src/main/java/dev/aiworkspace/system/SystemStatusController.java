package dev.aiworkspace.system;

import dev.aiworkspace.git.GitRunner;
import org.springframework.boot.info.BuildProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SystemStatusController {

    private final JdbcClient jdbc;
    private final BuildProperties build;
    private final GitRunner git;

    SystemStatusController(JdbcClient jdbc, BuildProperties build, GitRunner git) {
        this.jdbc = jdbc;
        this.build = build;
        this.git = git;
    }

    @GetMapping("/api/system/status")
    SystemStatus status() {
        return new SystemStatus(
                build.getVersion(),
                Runtime.version().toString(),
                queryText("SELECT sqlite_version()"),
                queryText(
                        "SELECT version FROM flyway_schema_history WHERE success = 1"
                                + " ORDER BY installed_rank DESC LIMIT 1"),
                git.version());
    }

    private String queryText(String sql) {
        return jdbc.sql(sql).query(String.class).single();
    }

    record SystemStatus(
            String appVersion,
            String javaVersion,
            String sqliteVersion,
            String schemaVersion,
            String gitVersion) {}
}
