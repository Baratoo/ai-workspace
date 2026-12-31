-- Versões de arquivos do Claude Code que o Git não acompanha, registradas quando mudam.
CREATE TABLE observation (
    sequence    INTEGER PRIMARY KEY AUTOINCREMENT,
    project_id  TEXT,
    root        TEXT NOT NULL,
    path        TEXT NOT NULL,
    -- Identifica o conteúdo original; nulo quando o arquivo sumiu.
    fingerprint TEXT,
    -- Texto guardado, com segredos ocultos; nulo quando não dá para guardar.
    object      TEXT,
    size        INTEGER NOT NULL,
    -- BASELINE: primeira vez que foi visto. APP: feito pelo aplicativo, já registrado como operação.
    source      TEXT NOT NULL CHECK (source IN ('BASELINE', 'APP', 'OUTSIDE')),
    observed_at TEXT NOT NULL
) STRICT;

CREATE INDEX observation_file ON observation (root, path, sequence);
