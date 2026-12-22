# language: pt
@RN-054
Funcionalidade: Pagamento pelo Mercado Pago e pela recepção

  Contexto:
    Dado um orçamento aprovado de 200,00

  @RN-022
  Cenário: Pagamento em análise não libera a entrega
    Quando a recepção gera a cobrança com QR Code
    E o Mercado Pago notifica por webhook o pagamento "em análise"
    Então a resposta é 200
    E o pedido de pagamento está "AGUARDANDO_PAGAMENTO"
    E nenhum evento "PagamentoConfirmado" é publicado

  @RN-022
  Cenário: Pagamento manual confirmado pela recepção libera a entrega
    Quando a recepção registra o pagamento manual
    Então o pagamento manual está "CONFIRMADO"
    E o evento "PagamentoConfirmado" é publicado para a OS com o campo "entregaLiberada" igual a "true"

  @RN-022 @RN-023
  Cenário: Webhook repetido conta um único pagamento
    Quando a recepção gera a cobrança com QR Code
    E o Mercado Pago notifica por webhook o pagamento "aprovado"
    E o Mercado Pago notifica por webhook o pagamento "aprovado"
    Então a resposta é 200
    E o evento "PagamentoConfirmado" é publicado 1 vez

  @RN-023
  Cenário: Pagamento pelo QR depois do pagamento manual é estornado
    Quando a recepção gera a cobrança com QR Code
    E a recepção registra o pagamento manual
    E o Mercado Pago notifica por webhook o pagamento "aprovado"
    Então o pedido de pagamento está "ESTORNADO"
    E o pagamento é estornado no Mercado Pago
    E o evento "PagamentoConfirmado" é publicado 1 vez

  @RN-023
  Cenário: Pagamento manual depois do pagamento pelo QR é recusado
    Quando a recepção gera a cobrança com QR Code
    E o Mercado Pago notifica por webhook o pagamento "aprovado"
    E a recepção tenta iniciar o pagamento manual
    Então a resposta é 409
    E o evento "PagamentoConfirmado" é publicado 1 vez

  @RN-024 @RN-025
  Esquema do Cenário: Pagamento <situacao> bloqueia a entrega, avisa a recepção e permite nova cobrança
    Quando a recepção gera a cobrança com QR Code
    E o Mercado Pago notifica por webhook o pagamento "<situacao>"
    Então o pedido de pagamento está "<status>"
    E nenhum evento "PagamentoConfirmado" é publicado
    E o "recepção" recebe por WhatsApp o aviso de "pagamento recusado ou expirado"
    Quando a recepção gera a cobrança com QR Code
    Então a resposta é 201
    E o pedido de pagamento está "AGUARDANDO_PAGAMENTO"

    Exemplos:
      | situacao | status    |
      | recusado | CANCELADO |
      | expirado | EXPIRADO  |

  @RN-026 @RN-025
  Cenário: Estorno informado pelo Mercado Pago bloqueia a entrega até novo pagamento
    Quando a recepção gera a cobrança com QR Code
    E o Mercado Pago notifica por webhook o pagamento "aprovado"
    E o Mercado Pago notifica por webhook o pagamento "estornado"
    Então o pedido de pagamento está "ESTORNADO"
    E o evento "PagamentoEstornado" é publicado para a OS
    Quando a recepção gera a cobrança com QR Code
    E o Mercado Pago notifica por webhook o pagamento "aprovado"
    Então o evento "PagamentoConfirmado" é publicado 2 vezes

  @RN-027
  Esquema do Cenário: Webhook <problema> é recusado
    Quando a recepção gera a cobrança com QR Code
    E chega um webhook de pagamento aprovado <problema>
    Então a resposta é 401
    E o pedido de pagamento está "AGUARDANDO_PAGAMENTO"
    E nenhum evento "PagamentoConfirmado" é publicado

    Exemplos:
      | problema                |
      | sem assinatura          |
      | com assinatura inválida |
      | com assinatura antiga   |
