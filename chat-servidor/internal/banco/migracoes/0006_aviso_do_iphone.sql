CREATE TABLE avisos_do_iphone (
  computador_id INTEGER PRIMARY KEY REFERENCES computadores(id) ON DELETE CASCADE,
  token TEXT NOT NULL,
  ambiente TEXT NOT NULL CHECK (ambiente IN ('producao', 'teste')),
  chave BLOB NOT NULL,
  nao_perturbe INTEGER NOT NULL DEFAULT 0,
  atualizado_em INTEGER NOT NULL
);
CREATE INDEX avisos_do_iphone_token ON avisos_do_iphone(token);
