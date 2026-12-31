-- O que o aplicativo gravou. O conteúdo fica cifrado em data/objects, pelo nome do objeto.
CREATE TABLE operation (
    sequence   INTEGER PRIMARY KEY AUTOINCREMENT,
    id         TEXT NOT NULL UNIQUE,
    project_id TEXT,
    type       TEXT NOT NULL,
    title      TEXT NOT NULL,
    meta       TEXT NOT NULL,
    created_at TEXT NOT NULL,
    undone_at  TEXT
) STRICT;

CREATE INDEX operation_project ON operation (project_id, sequence);

CREATE TABLE operation_file (
    operation_id  TEXT NOT NULL REFERENCES operation (id) ON DELETE CASCADE,
    position      INTEGER NOT NULL,
    root          TEXT NOT NULL,
    path          TEXT NOT NULL,
    before_object TEXT,
    after_object  TEXT,
    PRIMARY KEY (operation_id, position)
) STRICT;
