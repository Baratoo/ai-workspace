-- Origem mais completa: de onde atualizar. Nas instaladas pela 0.1, sai do endereço guardado.
ALTER TABLE imported_skill ADD COLUMN source_ref TEXT;

CREATE TABLE resource_label (
    kind  TEXT NOT NULL,
    name  TEXT NOT NULL COLLATE NOCASE,
    label TEXT NOT NULL COLLATE NOCASE,
    PRIMARY KEY (kind, name, label)
) STRICT;

CREATE TABLE skill_source (
    repository TEXT PRIMARY KEY COLLATE NOCASE,
    created_at TEXT NOT NULL
) STRICT;
