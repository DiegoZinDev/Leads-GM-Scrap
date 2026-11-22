CREATE TABLE IF NOT EXISTS usuario (
  id_usuario INTEGER PRIMARY KEY,
  username TEXT NOT NULL,
  email TEXT NOT NULL COLLATE NOCASE UNIQUE,
  senha TEXT NOT NULL,
  token TEXT,
  cpf TEXT UNIQUE,
  finalidade TEXT,
  empresa TEXT,
  ramo TEXT,
  servico TEXT,
  localidade TEXT,
  cargo TEXT,
  modalidade TEXT
);

CREATE TABLE IF NOT EXISTS cadastro_pendente (
  challenge TEXT PRIMARY KEY NOT NULL,
  email TEXT NOT NULL COLLATE NOCASE UNIQUE,
  username TEXT NOT NULL,
  senha TEXT NOT NULL,
  cpf TEXT NOT NULL,
  finalidade TEXT NOT NULL,
  empresa TEXT,
  ramo TEXT,
  servico TEXT,
  localidade TEXT,
  cargo TEXT,
  modalidade TEXT,
  codigo_hash TEXT NOT NULL,
  expira_em TEXT NOT NULL,
  tentativas INTEGER NOT NULL DEFAULT 0 CHECK (tentativas BETWEEN 0 AND 5),
  ultimo_envio TEXT NOT NULL,
  reenvios INTEGER NOT NULL DEFAULT 0 CHECK (reenvios BETWEEN 0 AND 5)
);

CREATE INDEX IF NOT EXISTS idx_cadastro_pendente_expira_em ON cadastro_pendente (expira_em);
