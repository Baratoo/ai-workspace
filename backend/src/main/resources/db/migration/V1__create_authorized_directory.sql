CREATE TABLE authorized_directory (
    id         TEXT PRIMARY KEY,
    path       TEXT NOT NULL UNIQUE COLLATE NOCASE,
    created_at TEXT NOT NULL
) STRICT;
