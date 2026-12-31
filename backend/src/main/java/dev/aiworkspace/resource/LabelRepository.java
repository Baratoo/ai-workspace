package dev.aiworkspace.resource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Categorias dadas pelo usuário. Ficam no aplicativo: os arquivos do Claude Code não mudam. */
@Repository
class LabelRepository {

    private final JdbcClient jdbc;

    LabelRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Pelo nome em minúsculas. */
    Map<String, List<String>> find(ResourceKind kind) {
        var result = new HashMap<String, List<String>>();
        jdbc.sql("SELECT name, label FROM resource_label WHERE kind = ? ORDER BY label")
                .param(kind.name())
                .query((rs, rowNum) ->
                        Map.entry(
                                rs.getString("name").toLowerCase(Locale.ROOT),
                                rs.getString("label")))
                .list()
                .forEach(entry ->
                        result.computeIfAbsent(entry.getKey(), key -> new ArrayList<>())
                                .add(entry.getValue()));
        return result;
    }

    @Transactional
    void replace(ResourceKind kind, String name, List<String> labels) {
        jdbc.sql("DELETE FROM resource_label WHERE kind = ? AND name = ?")
                .params(kind.name(), name)
                .update();
        for (var label : labels) {
            jdbc.sql("INSERT OR IGNORE INTO resource_label VALUES (?, ?, ?)")
                    .params(kind.name(), name, label.strip())
                    .update();
        }
    }
}
