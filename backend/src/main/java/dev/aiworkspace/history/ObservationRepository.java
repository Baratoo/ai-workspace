package dev.aiworkspace.history;

import dev.aiworkspace.change.ObjectReferences;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ObservationRepository implements ObjectReferences {

    static final int KEEP_PER_FILE = 50;
    static final long MAX_TOTAL_BYTES = 50L * 1024 * 1024;

    enum Source {
        BASELINE,
        APP,
        OUTSIDE
    }

    record Observation(
            long sequence,
            String projectId,
            Path root,
            String path,
            String fingerprint,
            String object,
            long size,
            Source source,
            Instant observedAt) {}

    private static final RowMapper<Observation> ROW_MAPPER =
            (rs, rowNum) ->
                    new Observation(
                            rs.getLong("sequence"),
                            rs.getString("project_id"),
                            Path.of(rs.getString("root")),
                            rs.getString("path"),
                            rs.getString("fingerprint"),
                            rs.getString("object"),
                            rs.getLong("size"),
                            Source.valueOf(rs.getString("source")),
                            Instant.parse(rs.getString("observed_at")));

    private final JdbcClient jdbc;

    ObservationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** O último registro de cada arquivo da raiz. */
    List<Observation> latest(Path root) {
        return jdbc.sql(
                        "SELECT * FROM observation WHERE sequence IN (SELECT max(sequence) FROM"
                                + " observation WHERE root = ? GROUP BY path)")
                .param(root.toString())
                .query(ROW_MAPPER)
                .list();
    }

    void insert(Observation item) {
        jdbc.sql(
                        "INSERT INTO observation (project_id, root, path, fingerprint, object, size,"
                                + " source, observed_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")
                .params(
                        item.projectId(),
                        item.root().toString(),
                        item.path(),
                        item.fingerprint(),
                        item.object(),
                        item.size(),
                        item.source().name(),
                        item.observedAt().toString())
                .update();
    }

    List<Observation> outside(
            String projectId, boolean personal, Instant from, Instant before, int limit) {
        return jdbc.sql(
                        """
                        SELECT * FROM observation
                        WHERE source = 'OUTSIDE' AND observed_at >= ? AND observed_at < ?
                          AND (project_id = ? OR (? = 1 AND project_id IS NULL))
                        ORDER BY sequence DESC LIMIT ?
                        """)
                .params(from.toString(), before.toString(), projectId, personal ? 1 : 0, limit)
                .query(ROW_MAPPER)
                .list();
    }

    Optional<Observation> find(long sequence) {
        return jdbc.sql("SELECT * FROM observation WHERE sequence = ?")
                .param(sequence)
                .query(ROW_MAPPER)
                .optional();
    }

    Optional<Observation> previous(Observation item) {
        return jdbc.sql(
                        "SELECT * FROM observation WHERE root = ? AND path = ? AND sequence < ?"
                                + " ORDER BY sequence DESC LIMIT 1")
                .params(item.root().toString(), item.path(), item.sequence())
                .query(ROW_MAPPER)
                .optional();
    }

    /** Aplica os limites. O registro mais novo de cada arquivo fica, para saber o que mudar. */
    void trim() {
        jdbc.sql(
                        """
                        DELETE FROM observation WHERE sequence IN (
                          SELECT sequence FROM (
                            SELECT sequence, row_number() OVER
                              (PARTITION BY root, path ORDER BY sequence DESC) AS position
                            FROM observation)
                          WHERE position > ?)
                        """)
                .param(KEEP_PER_FILE)
                .update();
        jdbc.sql(
                        """
                        DELETE FROM observation WHERE sequence IN (
                          SELECT sequence FROM (
                            SELECT sequence,
                              sum(size) OVER (ORDER BY sequence DESC) AS total,
                              row_number() OVER (PARTITION BY root, path ORDER BY sequence DESC)
                                AS position
                            FROM observation)
                          WHERE total > ? AND position > 1)
                        """)
                .param(MAX_TOTAL_BYTES)
                .update();
    }

    @Override
    public Set<String> objects() {
        trim();
        return new HashSet<>(
                jdbc.sql("SELECT DISTINCT object FROM observation WHERE object IS NOT NULL")
                        .query(String.class)
                        .list());
    }
}
