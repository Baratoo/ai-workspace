package dev.aiworkspace.resource;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ImportedSkillRepository {

    /**
     * @param ref branch ou tag de onde vêm as atualizações; nulo é o branch padrão
     * @param fingerprint conjunto de arquivos como veio do GitHub
     */
    record ImportedSkill(
            String id,
            String projectPath,
            String name,
            String sourceUrl,
            String commit,
            String ref,
            String fingerprint,
            Instant installedAt,
            Instant removedAt) {}

    private static final String SELECT =
            "SELECT id, project_path, name, source_url, commit_sha, source_ref, fingerprint,"
                    + " installed_at, removed_at FROM imported_skill ";

    private static final RowMapper<ImportedSkill> ROW_MAPPER =
            (rs, rowNum) ->
                    new ImportedSkill(
                            rs.getString("id"),
                            rs.getString("project_path"),
                            rs.getString("name"),
                            rs.getString("source_url"),
                            rs.getString("commit_sha"),
                            rs.getString("source_ref"),
                            rs.getString("fingerprint"),
                            Instant.parse(rs.getString("installed_at")),
                            rs.getString("removed_at") == null
                                    ? null
                                    : Instant.parse(rs.getString("removed_at")));

    private final JdbcClient jdbc;

    ImportedSkillRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<ImportedSkill> findInstalled(String projectPath, String name) {
        return jdbc.sql(SELECT + "WHERE project_path = ? AND name = ? AND removed_at IS NULL")
                .params(projectPath, name)
                .query(ROW_MAPPER)
                .optional();
    }

    /** Das removidas mais recentemente para as mais antigas. */
    List<ImportedSkill> findRemoved(String projectPath) {
        return jdbc.sql(
                        SELECT
                                + "WHERE project_path = ? AND removed_at IS NOT NULL"
                                + " ORDER BY removed_at DESC")
                .param(projectPath)
                .query(ROW_MAPPER)
                .list();
    }

    void insert(ImportedSkill skill) {
        jdbc.sql(
                        "INSERT INTO imported_skill (id, project_path, name, source_url,"
                                + " commit_sha, source_ref, fingerprint, installed_at)"
                                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)")
                .params(
                        skill.id(),
                        skill.projectPath(),
                        skill.name(),
                        skill.sourceUrl(),
                        skill.commit(),
                        skill.ref(),
                        skill.fingerprint(),
                        skill.installedAt().toString())
                .update();
    }

    void markInstalled(String id) {
        jdbc.sql("UPDATE imported_skill SET removed_at = NULL WHERE id = ?").param(id).update();
    }

    void delete(String id) {
        jdbc.sql("DELETE FROM imported_skill WHERE id = ?").param(id).update();
    }
}
