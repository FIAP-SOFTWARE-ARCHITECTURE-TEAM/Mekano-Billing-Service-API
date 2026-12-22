# language: pt
@RN-054
Funcionalidade: Fluxo completo de orçamento e pagamento no Billing
  Como oficina, quero que o diagnóstico concluído vire orçamento, cobrança e pagamento confirmado
  para que a entrega do veículo só seja liberada depois de paga.
  O Mercado Pago, o WhatsApp, a fila e os demais serviços são simulados; a API, as regras e o banco são reais.

  @fluxo-completo @RN-016 @RN-022 @RN-027 @RN-028 @RN-029
  Cenário: Do diagnóstico concluído ao pagamento confirmado pelo Mercado Pago
    Dado uma ordem de serviço nova
    Quando a OS informa pela fila o diagnóstico concluído com 1 serviço de 150,00 e 2 peças de 45,00
    Então a mensagem é consumida com sucesso
    E existe um orçamento "PENDENTE" de 240,00 com 3 itens
    E o evento "OrcamentoGerado" é publicado para a OS com o campo "valorTotal" igual a "240.00"
    E o "cliente" recebe por WhatsApp o aviso de "orçamento gerado"
    Quando o cliente aprova o orçamento
    Então o orçamento está "APROVADO"
    E o evento "OrcamentoAprovado" é publicado para a OS
    E o "cliente" recebe por WhatsApp o aviso de "orçamento aprovado"
    Quando a OS informa pela fila que foi finalizada
    Então o pedido de pagamento está "AGUARDANDO_PAGAMENTO"
    E o pedido tem QR Code do Mercado Pago de 240,00
    Quando o Mercado Pago notifica por webhook o pagamento "aprovado"
    Então a resposta é 200
    E o pedido de pagamento está "PAGO"
    E o evento "PagamentoConfirmado" é publicado para a OS com o campo "entregaLiberada" igual a "true"
    E o "cliente" recebe por WhatsApp o aviso de "pagamento confirmado"

  @RN-029
  Cenário: Reentrega do mesmo evento da fila não duplica o orçamento
    Dado uma ordem de serviço nova
    E a OS informa pela fila o diagnóstico concluído com 1 serviço de 100,00 e 1 peças de 20,00
    Quando a fila entrega novamente a mesma mensagem
    Então a mensagem é consumida com sucesso
    E a OS tem 1 orçamento
    E o evento "OrcamentoGerado" é publicado 1 vez
