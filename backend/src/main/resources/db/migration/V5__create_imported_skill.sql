-- Skills instaladas pelo aplicativo. As removidas ficam até serem restauradas ou expirarem.
CREATE TABLE imported_skill (
    id           TEXT PRIMARY KEY,
    project_path TEXT NOT NULL COLLATE NOCASE,
    name         TEXT NOT NULL COLLATE NOCASE,
    source_url   TEXT NOT NULL,
    commit_sha   TEXT NOT NULL,
    fingerprint  TEXT NOT NULL,
    installed_at TEXT NOT NULL,
    removed_at   TEXT
) STRICT;

CREATE UNIQUE INDEX imported_skill_installed ON imported_skill (project_path, name)
    WHERE removed_at IS NULL;
