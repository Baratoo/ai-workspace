-- O conteúdo fica em data/backups/<id>; aqui, só a que arquivo pertence.
CREATE TABLE file_backup (
    sequence   INTEGER PRIMARY KEY AUTOINCREMENT,
    id         TEXT NOT NULL UNIQUE,
    path       TEXT NOT NULL COLLATE NOCASE,
    size       INTEGER NOT NULL,
    created_at TEXT NOT NULL
) STRICT;

CREATE INDEX file_backup_path ON file_backup (path, sequence);
