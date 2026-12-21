-- RN-025: novo pedido de pagamento depois de expiração, cancelamento ou estorno. Só um pedido ativo por orçamento.
ALTER TABLE pedidos_pagamento DROP CONSTRAINT ux_pedidos_pagamento_orcamento_uuid;
CREATE UNIQUE INDEX ux_pedidos_pagamento_orcamento_ativo ON pedidos_pagamento (orcamento_uuid)
    WHERE status NOT IN ('CANCELADO', 'EXPIRADO', 'ESTORNADO');
CREATE INDEX ix_pedidos_pagamento_orcamento ON pedidos_pagamento (orcamento_uuid);
