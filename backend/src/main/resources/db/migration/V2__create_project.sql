-- Pastas da versão 0.0.1 viram diretórios que podem conter vários projetos.
ALTER TABLE authorized_directory ADD COLUMN kind TEXT NOT NULL DEFAULT 'COLLECTION'
    CHECK (kind IN ('PROJECT', 'COLLECTION'));

CREATE TABLE project (
    id           TEXT PRIMARY KEY,
    directory_id TEXT NOT NULL REFERENCES authorized_directory (id) ON DELETE CASCADE,
    path         TEXT NOT NULL UNIQUE COLLATE NOCASE,
    created_at   TEXT NOT NULL
) STRICT;

CREATE INDEX project_directory ON project (directory_id);
