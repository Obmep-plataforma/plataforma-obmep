ALTER TABLE questao ADD COLUMN primeiro_uso_em timestamptz;

CREATE UNIQUE INDEX uq_questao_origem_ativa
    ON questao (ano, fase, nivel, numero_original) WHERE ativo;
