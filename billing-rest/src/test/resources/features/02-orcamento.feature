# language: pt
@RN-054
Funcionalidade: Orçamento

  @RN-016 @RN-028
  Cenário: Orçamento criado manualmente obtém o cliente da OS para o aviso
    Dado uma ordem de serviço nova
    Quando a recepção cria manualmente um orçamento de 80,00 para a OS
    Então a resposta é 201
    E o "cliente" recebe por WhatsApp o aviso de "orçamento gerado"

  @RN-017 @RN-028
  Cenário: Orçamento sem aprovação expira em 72 horas
    Dado um orçamento pendente de 200,00 gerado pelo diagnóstico
    E o evento "OrcamentoGerado" é publicado com prazo de 72 horas
    Quando passam 71 horas sem aprovação e a rotina de expiração roda
    Então o orçamento está "PENDENTE"
    Quando passam 2 horas sem aprovação e a rotina de expiração roda
    Então o orçamento está "EXPIRADO"
    E o evento "OrcamentoExpirado" é publicado para a OS
    E o "cliente" recebe por WhatsApp o aviso de "orçamento expirado"
    Quando o cliente tenta aprovar o orçamento
    Então a resposta é 409

  @RN-018
  Cenário: Segundo orçamento para a OS com orçamento vigente é recusado
    Dado um orçamento pendente de 200,00 gerado pelo diagnóstico
    Quando a recepção cria manualmente um orçamento de 80,00 para a OS
    Então a resposta é 409
    Quando a OS informa pela fila o diagnóstico concluído com 1 serviço de 90,00 e 1 peças de 10,00
    Então a mensagem é enviada à fila de erros
    E a OS tem 1 orçamento

  @RN-018
  Cenário: Orçamento para OS inexistente é recusado
    Dado uma ordem de serviço que não existe
    Quando a recepção cria manualmente um orçamento de 80,00 para a OS
    Então a resposta é 404
    E a OS tem 0 orçamentos

  @RN-018 @RN-019
  Cenário: Novo orçamento é aceito depois de uma reprovação
    Dado um orçamento pendente de 200,00 gerado pelo diagnóstico
    E o cliente reprova o orçamento sem informar motivo
    Quando a OS informa pela fila o diagnóstico concluído com 1 serviço de 90,00 e 1 peças de 10,00
    Então a mensagem é consumida com sucesso
    E a OS tem 2 orçamentos

  @RN-019
  Cenário: Reprovação sem motivo
    Dado um orçamento pendente de 200,00 gerado pelo diagnóstico
    Quando o cliente reprova o orçamento sem informar motivo
    Então a resposta é 200
    E o orçamento está "REPROVADO"
    E o evento "OrcamentoReprovado" é publicado para a OS sem o campo "motivo"

  @RN-019
  Cenário: Reprovação com motivo
    Dado um orçamento pendente de 200,00 gerado pelo diagnóstico
    Quando o cliente reprova o orçamento com o motivo "Preço acima do esperado"
    Então o orçamento está "REPROVADO"
    E o evento "OrcamentoReprovado" é publicado para a OS com o campo "motivo" igual a "Preço acima do esperado"

  @RN-021
  Cenário: Item com valor unitário zero é recusado
    Dado uma ordem de serviço nova
    Quando a recepção cria manualmente um orçamento de 0,00 para a OS
    Então a resposta é 400
    Quando a OS informa pela fila o diagnóstico concluído com 1 serviço de 0,00 e 1 peças de 10,00
    Então a mensagem é enviada à fila de erros
    E a OS tem 0 orçamentos

  @RN-018 @RN-043
  Cenário: Orçamento substituído por recusa de reserva não cancela a OS
    Dado um orçamento aprovado de 200,00
    Quando a OS pede pela fila que o orçamento seja refeito
    Então a mensagem é consumida com sucesso
    E o orçamento está "CANCELADO"
    E a OS tem 2 orçamentos
    E o evento "OrcamentoGerado" é publicado 2 vezes
    E nenhum evento "OrcamentoReprovado" é publicado
    E nenhum evento "OrcamentoExpirado" é publicado
