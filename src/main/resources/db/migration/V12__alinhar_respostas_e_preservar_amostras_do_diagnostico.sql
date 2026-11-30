ALTER TABLE item_diagnostico DROP CONSTRAINT item_diagnostico_resposta_check;

UPDATE item_diagnostico SET resposta = 'EM_ESTUDO' WHERE resposta = 'REVISAO';

ALTER TABLE item_diagnostico ADD CONSTRAINT ck_item_diagnostico_opcao
    CHECK (resposta IN ('DOMINADO', 'EM_ESTUDO', 'NAO_ESTUDADO'));

UPDATE questao q
SET primeiro_uso_em = LEAST(q.primeiro_uso_em, usos.primeiro_uso)
FROM (
    SELECT i.questao_amostra_id, MIN(d.iniciado_em) AS primeiro_uso
    FROM item_diagnostico i
    JOIN diagnostico d ON d.id = i.diagnostico_id
    GROUP BY i.questao_amostra_id
) usos
WHERE q.id = usos.questao_amostra_id;
