-- PENDING é gravado antes do primeiro arquivo: se o aplicativo cair no meio, a abertura seguinte volta
-- ao que era. RECOVERED é a operação que voltou inteira; as demais ficam DONE.
ALTER TABLE operation ADD COLUMN state TEXT NOT NULL DEFAULT 'DONE';
