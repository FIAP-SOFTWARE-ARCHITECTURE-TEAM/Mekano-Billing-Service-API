# language: pt
@RN-054 @RN-020 @RN-059
Funcionalidade: Adendo de orçamento

  Cenário: Adendo aprovado gera cobrança só do valor adicional
    Dado um orçamento aprovado de 200,00
    E a recepção gera a cobrança com QR Code
    E o Mercado Pago notifica por webhook o pagamento "aprovado"
    Quando o mecânico emite um adendo de 90,00
    Então a resposta é 201
    E o cliente aprova o orçamento
    Quando a recepção gera a cobrança com QR Code
    Então o pedido tem QR Code do Mercado Pago de 90,00
    Quando o Mercado Pago notifica por webhook o pagamento "aprovado"
    Então o pedido de pagamento está "PAGO"
    E o evento "PagamentoConfirmado" é publicado 2 vezes
    E o último evento "PagamentoConfirmado" tem o campo "entregaLiberada" igual a "true"

  Cenário: Entrega não é liberada enquanto houver adendo aprovado sem pagamento
    Dado um orçamento aprovado de 200,00
    E o mecânico emite um adendo de 90,00
    E o cliente aprova o orçamento
    Quando a recepção gera a cobrança do orçamento original
    E o Mercado Pago notifica por webhook o pagamento "aprovado"
    Então o último evento "PagamentoConfirmado" tem o campo "entregaLiberada" igual a "false"

  Cenário: Adendo recusado não afeta o orçamento original
    Dado um orçamento aprovado de 200,00
    Quando o mecânico emite um adendo de 90,00
    E o cliente reprova o orçamento sem informar motivo
    Então o orçamento está "REPROVADO"
    E o orçamento original continua "APROVADO"
    E o evento "OrcamentoReprovado" é publicado para a OS com o campo "tipo" igual a "ADENDO"

  Cenário: Adendo não aprovado expira em 72 horas
    Dado um orçamento aprovado de 200,00
    Quando o mecânico emite um adendo de 90,00
    E passam 73 horas sem aprovação e a rotina de expiração roda
    Então o orçamento está "EXPIRADO"
    E o orçamento original continua "APROVADO"
    E o evento "OrcamentoExpirado" é publicado para a OS com o campo "tipo" igual a "ADENDO"

  Cenário: Cliente não pode emitir adendo
    Dado um orçamento aprovado de 200,00
    Quando o cliente tenta emitir um adendo de 90,00
    Então a resposta é 403
    E a OS tem 1 orçamento

  @RN-043
  Cenário: Adendo devolvido a pendente por recusa de reserva tem o prazo recomeçado
    Dado um orçamento aprovado de 200,00
    E o mecânico emite um adendo de 90,00
    Quando passam 71 horas sem aprovação e a rotina de expiração roda
    E o cliente aprova o orçamento
    E a OS pede pela fila que o adendo seja refeito
    Então a mensagem é consumida com sucesso
    E o orçamento está "PENDENTE"
    Quando passam 2 horas sem aprovação e a rotina de expiração roda
    Então o orçamento está "PENDENTE"
    Quando passam 71 horas sem aprovação e a rotina de expiração roda
    Então o orçamento está "EXPIRADO"
