package dev.aiworkspace.workspace;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class AuthorizedDirectoryRepository {

    private static final String SELECT =
            "SELECT id, path, kind, created_at FROM authorized_directory ";

    private static final RowMapper<AuthorizedDirectory> ROW_MAPPER =
            (rs, rowNum) ->
                    new AuthorizedDirectory(
                            rs.getString("id"),
                            rs.getString("path"),
                            AuthorizedDirectory.Kind.valueOf(rs.getString("kind")),
                            Instant.parse(rs.getString("created_at")));

    private final JdbcClient jdbc;

    AuthorizedDirectoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<AuthorizedDirectory> findAll() {
        return jdbc.sql(SELECT + "ORDER BY path").query(ROW_MAPPER).list();
    }

    Optional<AuthorizedDirectory> findById(String id) {
        return jdbc.sql(SELECT + "WHERE id = ?").param(id).query(ROW_MAPPER).optional();
    }

    /** Insere a pasta ou reaproveita a existente; um projeto individual pode virar diretório. */
    AuthorizedDirectory save(AuthorizedDirectory directory) {
        jdbc.sql(
                        """
                        INSERT INTO authorized_directory (id, path, kind, created_at)
                        VALUES (?, ?, ?, ?)
                        ON CONFLICT (path) DO UPDATE SET kind = 'COLLECTION'
                        WHERE excluded.kind = 'COLLECTION'
                        """)
                .params(
                        directory.id(),
                        directory.path(),
                        directory.kind().name(),
                        directory.createdAt().toString())
                .update();
        return jdbc.sql(SELECT + "WHERE path = ?")
                .param(directory.path())
                .query(ROW_MAPPER)
                .single();
    }

    boolean deleteById(String id) {
        return jdbc.sql("DELETE FROM authorized_directory WHERE id = ?").param(id).update() > 0;
    }
}
