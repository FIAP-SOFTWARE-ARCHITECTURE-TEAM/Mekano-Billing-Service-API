-- RN-016/RN-017/RN-018/RN-019/RN-020/RN-021/RN-043: evolução de orcamentos e itens_orcamento.
ALTER TABLE orcamentos ADD COLUMN cliente_uuid UUID;
ALTER TABLE orcamentos ADD COLUMN tipo VARCHAR(10) NOT NULL DEFAULT 'INICIAL';
ALTER TABLE orcamentos ADD COLUMN orcamento_origem_uuid UUID;
ALTER TABLE orcamentos ADD COLUMN substituido_por_uuid UUID;
ALTER TABLE orcamentos ADD COLUMN motivo_reprovacao VARCHAR(255);

ALTER TABLE orcamentos
    ADD CONSTRAINT fk_orcamentos_origem FOREIGN KEY (orcamento_origem_uuid) REFERENCES orcamentos (uuid);
-- Adiada até o commit: o orçamento cancelado é gravado antes do que o substitui (RN-043).
ALTER TABLE orcamentos
    ADD CONSTRAINT fk_orcamentos_substituido_por FOREIGN KEY (substituido_por_uuid)
        REFERENCES orcamentos (uuid) DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE orcamentos DROP CONSTRAINT ck_orcamentos_status;
ALTER TABLE orcamentos ADD CONSTRAINT ck_orcamentos_status
    CHECK (status IN ('PENDENTE', 'APROVADO', 'REPROVADO', 'EXPIRADO', 'CANCELADO'));
ALTER TABLE orcamentos ADD CONSTRAINT ck_orcamentos_tipo CHECK (tipo IN ('INICIAL', 'ADENDO'));
ALTER TABLE orcamentos ADD CONSTRAINT ck_orcamentos_adendo_origem
    CHECK ((tipo = 'ADENDO') = (orcamento_origem_uuid IS NOT NULL));
ALTER TABLE orcamentos ADD CONSTRAINT ck_orcamentos_cancelado_substituido
    CHECK ((status = 'CANCELADO') = (substituido_por_uuid IS NOT NULL));

-- RN-018: um orçamento inicial vigente por OS (o cancelado e substituído fica fora do índice).
CREATE UNIQUE INDEX ux_orcamentos_os_vigente ON orcamentos (ordem_servico_uuid)
    WHERE tipo = 'INICIAL' AND status IN ('PENDENTE', 'APROVADO');

-- RN-017: apoio ao job de expiração.
CREATE INDEX ix_orcamentos_status_expira_em ON orcamentos (status, expira_em);

-- RN-021: valor unitário maior que zero. NOT VALID preserva linhas antigas com valor zero.
ALTER TABLE itens_orcamento DROP CONSTRAINT ck_itens_orcamento_valor;
ALTER TABLE itens_orcamento ADD CONSTRAINT ck_itens_orcamento_valor CHECK (valor_unitario > 0) NOT VALID;

-- RN-016: origem do item no diagnóstico.
ALTER TABLE itens_orcamento ADD COLUMN tipo VARCHAR(10);
ALTER TABLE itens_orcamento ADD COLUMN referencia_uuid UUID;
ALTER TABLE itens_orcamento ADD CONSTRAINT ck_itens_orcamento_tipo CHECK (tipo IS NULL OR tipo IN ('PECA', 'SERVICO'));
