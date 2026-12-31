package dev.aiworkspace.project;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ProjectRepository {

    private static final String SELECT = "SELECT id, directory_id, path, created_at FROM project ";

    private static final RowMapper<Project> ROW_MAPPER =
            (rs, rowNum) ->
                    new Project(
                            rs.getString("id"),
                            rs.getString("directory_id"),
                            rs.getString("path"),
                            java.time.Instant.parse(rs.getString("created_at")));

    private final JdbcClient jdbc;

    ProjectRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Project> findAll() {
        return jdbc.sql(SELECT + "ORDER BY path").query(ROW_MAPPER).list();
    }

    Optional<Project> findById(String id) {
        return jdbc.sql(SELECT + "WHERE id = ?").param(id).query(ROW_MAPPER).optional();
    }

    /** O caminho é único: adicionar de novo devolve o projeto que já existe. */
    Project save(Project project) {
        jdbc.sql(
                        "INSERT INTO project (id, directory_id, path, created_at)"
                                + " VALUES (?, ?, ?, ?) ON CONFLICT (path) DO NOTHING")
                .params(
                        project.id(),
                        project.directoryId(),
                        project.path(),
                        project.createdAt().toString())
                .update();
        return jdbc.sql(SELECT + "WHERE path = ?").param(project.path()).query(ROW_MAPPER).single();
    }

    int countByDirectory(String directoryId) {
        return jdbc.sql("SELECT count(*) FROM project WHERE directory_id = ?")
                .param(directoryId)
                .query(Integer.class)
                .single();
    }

    boolean deleteById(String id) {
        return jdbc.sql("DELETE FROM project WHERE id = ?").param(id).update() > 0;
    }
}
