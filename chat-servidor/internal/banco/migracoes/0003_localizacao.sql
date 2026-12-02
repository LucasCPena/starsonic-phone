ALTER TABLE empresas ADD COLUMN localizacao INTEGER NOT NULL DEFAULT 0;
ALTER TABLE empresas ADD COLUMN expediente TEXT;
ALTER TABLE pessoas ADD COLUMN manda_localizacao INTEGER NOT NULL DEFAULT 0;
ALTER TABLE pessoas ADD COLUMN pausada_em INTEGER;
ALTER TABLE pessoas ADD COLUMN pausada_por TEXT;
ALTER TABLE computadores ADD COLUMN tipo TEXT NOT NULL DEFAULT 'computador' CHECK (tipo IN ('computador', 'celular'));
ALTER TABLE computadores ADD COLUMN mostra_mapa INTEGER NOT NULL DEFAULT 0;
