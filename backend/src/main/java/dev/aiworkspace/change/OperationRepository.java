package dev.aiworkspace.change;

import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class OperationRepository implements ObjectReferences {

    private static final int KEEP = 1_000;
    private static final JsonMapper JSON = JsonMapper.shared();

    public record Operation(
            String id,
            String projectId,
            String type,
            String title,
            Map<String, String> meta,
            Instant createdAt,
            Instant undoneAt) {}

    record StoredFile(Path root, String path, String before, String after) {}

    private static final RowMapper<Operation> ROW_MAPPER =
            (rs, rowNum) ->
                    new Operation(
                            rs.getString("id"),
                            rs.getString("project_id"),
                            rs.getString("type"),
                            rs.getString("title"),
                            JSON.readValue(
                                    rs.getString("meta"),
                                    new TypeReference<Map<String, String>>() {}),
                            Instant.parse(rs.getString("created_at")),
                            rs.getString("undone_at") == null
                                    ? null
                                    : Instant.parse(rs.getString("undone_at")));

    private final JdbcClient jdbc;

    OperationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Confirmado antes de tocar nos arquivos, para que uma queda no meio possa ser desfeita. */
    void insertPending(String id, Draft draft, List<StoredFile> files) {
        insert(id, draft, files, "PENDING");
    }

    void insert(String id, Draft draft, List<StoredFile> files) {
        insert(id, draft, files, "DONE");
    }

    private void insert(String id, Draft draft, List<StoredFile> files, String state) {
        jdbc.sql(
                        "INSERT INTO operation (id, project_id, type, title, meta, created_at,"
                                + " state) VALUES (?, ?, ?, ?, ?, ?, ?)")
                .params(
                        id,
                        draft.projectId(),
                        draft.type(),
                        draft.title(),
                        JSON.writeValueAsString(draft.meta()),
                        Instant.now().toString(),
                        state)
                .update();
        for (var index = 0; index < files.size(); index++) {
            var file = files.get(index);
            jdbc.sql("INSERT INTO operation_file VALUES (?, ?, ?, ?, ?, ?)")
                    .params(
                            id,
                            index,
                            file.root().toString(),
                            file.path(),
                            file.before(),
                            file.after())
                    .update();
        }
    }

    /** Sem projeto, traz todas. Da mais nova para a mais antiga. */
    public List<Operation> find(String projectId, int limit) {
        return jdbc.sql(
                        "SELECT * FROM operation WHERE state <> 'PENDING' AND (? IS NULL OR"
                                + " project_id = ?)"
                                + " ORDER BY sequence DESC LIMIT ?")
                .params(projectId, projectId, limit)
                .query(ROW_MAPPER)
                .list();
    }

    /** Operações que mexeram no arquivo ou em algo dentro da pasta, da mais nova para a antiga. */
    List<Operation> touching(String root, String location) {
        return jdbc.sql(
                        "SELECT * FROM operation WHERE state = 'DONE' AND id IN (SELECT operation_id FROM operation_file"
                                + " WHERE root = ? AND (path = ? OR substr(path, 1, ?) = ?))"
                                + " ORDER BY sequence DESC")
                .params(root, location, location.length() + 1, location + "/")
                .query(ROW_MAPPER)
                .list();
    }

    Optional<Operation> findById(String id) {
        return jdbc.sql("SELECT * FROM operation WHERE id = ?")
                .param(id)
                .query(ROW_MAPPER)
                .optional();
    }

    List<StoredFile> files(String id) {
        return jdbc.sql("SELECT * FROM operation_file WHERE operation_id = ? ORDER BY position")
                .param(id)
                .query((rs, rowNum) ->
                        new StoredFile(
                                Path.of(rs.getString("root")),
                                rs.getString("path"),
                                rs.getString("before_object"),
                                rs.getString("after_object")))
                .list();
    }

    List<Operation> pending() {
        return jdbc.sql("SELECT * FROM operation WHERE state = 'PENDING' ORDER BY sequence DESC")
                .query(ROW_MAPPER)
                .list();
    }

    void markDone(String id) {
        jdbc.sql("UPDATE operation SET state = 'DONE' WHERE id = ?").param(id).update();
    }

    /** Continua no histórico; se voltou inteira ao que era, aparece como desfeita. */
    void markInterrupted(String id, boolean recovered) {
        jdbc.sql(
                        "UPDATE operation SET state = ?, undone_at = ?, title = 'Interrompida: ' ||"
                                + " title WHERE id = ?")
                .params(
                        recovered ? "RECOVERED" : "DONE",
                        recovered ? Instant.now().toString() : null,
                        id)
                .update();
    }

    void delete(String id) {
        jdbc.sql("DELETE FROM operation WHERE id = ?").param(id).update();
    }

    void markUndone(String id) {
        jdbc.sql("UPDATE operation SET undone_at = ? WHERE id = ?")
                .params(Instant.now().toString(), id)
                .update();
    }

    /**
     * @param name nulo quando a operação apagou o arquivo
     */
    public record Written(String name) {}

    /** O que a última operação deixou neste arquivo. */
    public Optional<Written> lastWritten(String root, String path) {
        return jdbc.sql(
                        "SELECT f.after_object FROM operation_file f JOIN operation o ON o.id ="
                                + " f.operation_id WHERE o.state = 'DONE' AND f.root = ? AND f.path = ?"
                                + " ORDER BY o.sequence DESC LIMIT 1")
                .params(root, path)
                .query((rs, rowNum) -> new Written(rs.getString(1)))
                .optional();
    }

    private void trim() {
        jdbc.sql(
                        "DELETE FROM operation WHERE sequence <="
                                + " (SELECT max(sequence) FROM operation) - ?")
                .param(KEEP)
                .update();
    }

    @Override
    public Set<String> objects() {
        trim();
        return new HashSet<>(
                jdbc.sql(
                                "SELECT before_object FROM operation_file WHERE before_object IS NOT"
                                        + " NULL UNION SELECT after_object FROM operation_file"
                                        + " WHERE after_object IS NOT NULL")
                        .query(String.class)
                        .list());
    }
}
