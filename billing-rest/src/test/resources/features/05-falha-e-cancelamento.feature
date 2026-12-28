# language: pt
@RN-054
Funcionalidade: Falha na cobrança e cancelamento da OS

  @RN-014
  Cenário: Mercado Pago indisponível na cobrança automática
    Dado um orçamento aprovado de 200,00
    E o Mercado Pago está indisponível
    Quando a OS informa pela fila que foi finalizada
    Então a mensagem é consumida com sucesso
    E o pedido de pagamento está "FALHA"
    E o evento "CobrancaFalhou" é publicado para a OS
    Quando o Mercado Pago volta a responder
    E a recepção tenta novamente a cobrança
    Então o pedido de pagamento está "AGUARDANDO_PAGAMENTO"

  @RN-014
  Cenário: OS finalizada sem orçamento aprovado
    Dado um orçamento pendente de 200,00 gerado pelo diagnóstico
    Quando a OS informa pela fila que foi finalizada
    Então o evento "CobrancaFalhou" é publicado para a OS

  @RN-004 @RN-026
  Cenário: OS cancelada depois do pagamento pelo QR estorna no Mercado Pago
    Dado um orçamento aprovado de 200,00
    E a recepção gera a cobrança com QR Code
    E o Mercado Pago notifica por webhook o pagamento "aprovado"
    Quando a OS informa pela fila que foi cancelada
    Então o pedido de pagamento está "ESTORNADO"
    E o pagamento é estornado no Mercado Pago
    E o evento "PagamentoEstornado" é publicado para a OS

  @RN-004 @RN-026
  Cenário: OS cancelada depois do pagamento manual pede estorno à recepção
    Dado um orçamento aprovado de 200,00
    E a recepção registra o pagamento manual
    Quando a OS informa pela fila que foi cancelada
    Então o evento "PagamentoEstornado" é publicado para a OS
    E o "recepção" recebe por WhatsApp o aviso de "estorno manual pendente"

  @RN-004
  Cenário: OS cancelada com cobrança em aberto cancela o pedido
    Dado um orçamento aprovado de 200,00
    E a recepção gera a cobrança com QR Code
    Quando a OS informa pela fila que foi cancelada
    Então o pedido de pagamento está "CANCELADO"
    E nenhum evento "PagamentoConfirmado" é publicado
