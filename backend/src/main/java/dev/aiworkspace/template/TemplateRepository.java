package dev.aiworkspace.template;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class TemplateRepository {

    /**
     * @param content o mesmo JSON da exportação
     */
    record Row(
            String id,
            String name,
            String description,
            String content,
            Instant createdAt,
            Instant updatedAt) {}

    private static final RowMapper<Row> ROW_MAPPER =
            (rs, rowNum) ->
                    new Row(
                            rs.getString("id"),
                            rs.getString("name"),
                            rs.getString("description"),
                            rs.getString("content"),
                            Instant.parse(rs.getString("created_at")),
                            Instant.parse(rs.getString("updated_at")));

    private final JdbcClient jdbc;

    TemplateRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Row> findAll() {
        return jdbc.sql("SELECT * FROM template ORDER BY name COLLATE NOCASE, created_at")
                .query(ROW_MAPPER)
                .list();
    }

    Optional<Row> find(String id) {
        return jdbc.sql("SELECT * FROM template WHERE id = ?")
                .param(id)
                .query(ROW_MAPPER)
                .optional();
    }

    void save(Row row) {
        jdbc.sql(
                        "INSERT INTO template (id, name, description, content, created_at,"
                                + " updated_at) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO UPDATE"
                                + " SET name = excluded.name, description = excluded.description,"
                                + " content = excluded.content, updated_at = excluded.updated_at")
                .params(
                        row.id(),
                        row.name(),
                        row.description(),
                        row.content(),
                        row.createdAt().toString(),
                        row.updatedAt().toString())
                .update();
    }

    boolean delete(String id) {
        return jdbc.sql("DELETE FROM template WHERE id = ?").param(id).update() == 1;
    }
}
