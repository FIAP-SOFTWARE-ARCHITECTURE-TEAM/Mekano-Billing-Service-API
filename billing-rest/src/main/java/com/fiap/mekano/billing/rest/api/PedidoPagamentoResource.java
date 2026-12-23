package com.fiap.mekano.billing.rest.api;

import com.fiap.mekano.billing.application.service.pedidopagamento.PedidoPagamentoService;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.rest.api.dto.CriarPedidoPagamentoRequest;
import com.fiap.mekano.billing.rest.api.dto.PedidoPagamentoResponse;
import com.fiap.mekano.billing.rest.security.AcessoCliente;
import com.fiap.mekano.billing.rest.security.Perfis;
import com.fiap.mekano.billing.rest.qrcode.QrCodePngGenerator;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.List;
import java.util.UUID;

@RequestScoped
@Path("/mercado-pago/pedidos")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Pedidos Mercado Pago",
        description = "Pedidos de pagamento com QR Code dinâmico (Orders API). O `pedidoUuid` usado nas "
                + "rotas é sempre o UUID interno do pedido no Billing; o identificador do Mercado Pago "
                + "é `mercadoPagoOrderId`.")
public class PedidoPagamentoResource {

    private static final int TAMANHO_MINIMO_QR = 100;
    private static final int TAMANHO_MAXIMO_QR = 1000;

    private static final String DESCRICAO_PEDIDO_UUID =
            "UUID interno do pedido de pagamento no Billing (campo `uuid` retornado na criação). "
                    + "Não é o `mercadoPagoOrderId` do Mercado Pago, nem o UUID do orçamento ou da OS.";

    private final PedidoPagamentoService pedidoPagamentoService;
    private final QrCodePngGenerator qrCodePngGenerator;
    private final AcessoCliente acessoCliente;
    private final UriInfo uriInfo;

    @Inject
    public PedidoPagamentoResource(PedidoPagamentoService pedidoPagamentoService,
                                   QrCodePngGenerator qrCodePngGenerator, AcessoCliente acessoCliente,
                                   @Context UriInfo uriInfo) {
        this.pedidoPagamentoService = pedidoPagamentoService;
        this.qrCodePngGenerator = qrCodePngGenerator;
        this.acessoCliente = acessoCliente;
        this.uriInfo = uriInfo;
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Perfis({Perfis.RECEPCIONISTA, Perfis.CLIENTE})
    @Operation(operationId = "criarPedidoPagamento",
            summary = "Cria ou reaproveita o pedido de pagamento com QR dinâmico",
            description = "Ingresso idempotente por orçamento. Informe `orcamentoUuid` ou "
                    + "`ordemServicoUuid` (ao menos um). Retorna 201 quando cria um novo pedido e 200 "
                    + "quando já existe um pedido para o orçamento. Pedidos existentes em PENDENTE ou "
                    + "FALHA são reprocessados no Mercado Pago.")
    @APIResponses({
            @APIResponse(responseCode = "201", description = "Pedido criado"),
            @APIResponse(responseCode = "200", description = "Pedido já existente para o orçamento"),
            @APIResponse(responseCode = "404",
                    description = "Orçamento não encontrado ou nenhum orçamento aprovado para a OS"),
            @APIResponse(responseCode = "409",
                    description = "Orçamento não aprovado, OS divergente ou múltiplos orçamentos aprovados"),
            @APIResponse(responseCode = "400",
                    description = "Nem orcamentoUuid nem ordemServicoUuid foram informados")
    })
    public Response criar(
            @RequestBody(description = "Orçamento aprovado que originará o pedido. Use orcamentoUuid ou "
                    + "ordemServicoUuid; se ambos forem informados, precisam pertencer à mesma OS.")
            @NotNull @Valid CriarPedidoPagamentoRequest request) {
        if (request.orcamentoUuid() != null) {
            acessoCliente.exigirDonoDoOrcamento(request.orcamentoUuid());
        } else {
            acessoCliente.exigirDonoDaOrdemServico(request.ordemServicoUuid());
        }
        var resultado = pedidoPagamentoService.criar(
                request.ordemServicoUuid(), request.orcamentoUuid());
        PedidoPagamento pedido = pedidoPagamentoService.buscar(resultado.pedido().getUuid());
        PedidoPagamentoResponse body = PedidoPagamentoResponse.from(pedido);
        if (!resultado.novo()) {
            return Response.ok(body).build();
        }
        return Response.created(uriInfo.getAbsolutePathBuilder()
                        .path(pedido.getUuid().toString())
                        .build())
                .entity(body)
                .build();
    }

    @GET
    @Path("/{pedidoUuid}")
    @Perfis({Perfis.RECEPCIONISTA, Perfis.CLIENTE})
    @Operation(operationId = "buscarPedidoPagamento",
            summary = "Consulta um pedido de pagamento pelo UUID interno",
            description = "Retorna o pedido de pagamento usando o UUID interno do Billing. "
                    + "Não aceita o mercadoPagoOrderId nem o UUID do orçamento/OS.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Pedido encontrado"),
            @APIResponse(responseCode = "404", description = "Pedido não encontrado")
    })
    public PedidoPagamentoResponse buscar(
            @Parameter(description = DESCRICAO_PEDIDO_UUID, required = true)
            @PathParam("pedidoUuid") UUID pedidoUuid) {
        return PedidoPagamentoResponse.from(buscarDoCliente(pedidoUuid));
    }

    @GET
    @Perfis({Perfis.RECEPCIONISTA, Perfis.CLIENTE})
    @Operation(operationId = "listarPedidosPagamento",
            summary = "Lista os pedidos de pagamento de uma ordem de serviço",
            description = "Retorna todos os pedidos de pagamento vinculados ao UUID da OS informado. "
                    + "O UUID é o identificador da OS no serviço de OS, não o UUID do pedido nem o "
                    + "do orçamento.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Lista de pedidos da OS"),
            @APIResponse(responseCode = "400", description = "ordemServicoUuid não informado")
    })
    public List<PedidoPagamentoResponse> listar(
            @Parameter(description = "UUID da Ordem de Serviço (OS) no serviço de OS, externo ao Billing.",
                    required = true)
            @QueryParam("ordemServicoUuid") UUID ordemServicoUuid) {
        acessoCliente.exigirDonoDaOrdemServico(ordemServicoUuid);
        return pedidoPagamentoService.listarPorOrdemServico(ordemServicoUuid).stream()
                .map(PedidoPagamentoResponse::from)
                .toList();
    }

    @GET
    @Path("/{pedidoUuid}/qrcode.png")
    @Produces("image/png")
    @Perfis({Perfis.RECEPCIONISTA, Perfis.CLIENTE})
    @Operation(operationId = "gerarQrCodePedidoPagamento",
            summary = "Gera o QR Code do pedido em PNG",
            description = "Gera a imagem PNG a partir do payload `qrData` do pedido. O QR só existe depois "
                    + "que o pedido foi criado no Mercado Pago (status AGUARDANDO_PAGAMENTO).")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Imagem PNG do QR Code",
                    content = @Content(mediaType = "image/png",
                            schema = @Schema(type = SchemaType.STRING, format = "binary"))),
            @APIResponse(responseCode = "404", description = "Pedido não encontrado"),
            @APIResponse(responseCode = "409", description = "QR Code ainda não disponível para o pedido"),
            @APIResponse(responseCode = "400", description = "Tamanho fora do intervalo 100..1000")
    })
    public Response qrCode(
            @Parameter(description = DESCRICAO_PEDIDO_UUID, required = true)
            @PathParam("pedidoUuid") UUID pedidoUuid,
            @Parameter(description = "Largura/altura da imagem em pixels. Padrão 320; mínimo 100 e máximo 1000.")
            @QueryParam("size") Integer size) {
        int tamanho = size == null ? 320 : size;
        if (tamanho < TAMANHO_MINIMO_QR || tamanho > TAMANHO_MAXIMO_QR) {
            throw new DomainException(400, "tamanho do QR Code deve estar entre "
                    + TAMANHO_MINIMO_QR + " e " + TAMANHO_MAXIMO_QR);
        }
        PedidoPagamento pedido = buscarDoCliente(pedidoUuid);
        if (pedido.getQrData() == null) {
            throw new DomainException(409, "QR Code ainda não está disponível para o pedido " + pedidoUuid);
        }
        byte[] imagem = qrCodePngGenerator.gerar(pedido.getQrData(), tamanho);
        return Response.ok(imagem, "image/png")
                .header("Content-Disposition", "inline; filename=\"pedido-" + pedidoUuid + ".png\"")
                .build();
    }

    @POST
    @Path("/{pedidoUuid}/sincronizar")
    @Perfis({Perfis.RECEPCIONISTA})
    @Operation(operationId = "sincronizarPedidoPagamento",
            summary = "Sincroniza o status do pedido com o Mercado Pago",
            description = "Consulta o Mercado Pago usando o `mercadoPagoOrderId` e atualiza o status local "
                    + "(PAGO, CANCELADO, EXPIRADO ou ESTORNADO). Pedidos já finalizados retornam sem "
                    + "alteração; pedidos sem identificador do Mercado Pago retornam 409.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Pedido sincronizado"),
            @APIResponse(responseCode = "404", description = "Pedido não encontrado"),
            @APIResponse(responseCode = "409",
                    description = "Pedido ainda não possui identificador do Mercado Pago")
    })
    public PedidoPagamentoResponse sincronizar(
            @Parameter(description = DESCRICAO_PEDIDO_UUID, required = true)
            @PathParam("pedidoUuid") UUID pedidoUuid) {
        return PedidoPagamentoResponse.from(pedidoPagamentoService.sincronizar(pedidoUuid));
    }

    @POST
    @Path("/{pedidoUuid}/tentar-novamente")
    @Perfis({Perfis.RECEPCIONISTA, Perfis.CLIENTE})
    @Operation(operationId = "tentarNovamentePedidoPagamento",
            summary = "Reprocessa a criação do pedido no Mercado Pago",
            description = "Tenta novamente criar a order no Mercado Pago quando o pedido local está em "
                    + "PENDENTE ou FALHA (por exemplo, após timeout do gateway). Em caso de sucesso, o "
                    + "pedido passa a AGUARDANDO_PAGAMENTO e recebe um novo QR Code. Para outros status, "
                    + "retorna 409.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Pedido reprocessado"),
            @APIResponse(responseCode = "404", description = "Pedido não encontrado"),
            @APIResponse(responseCode = "409", description = "Status do pedido não permite nova tentativa")
    })
    public PedidoPagamentoResponse tentarNovamente(
            @Parameter(description = DESCRICAO_PEDIDO_UUID, required = true)
            @PathParam("pedidoUuid") UUID pedidoUuid) {
        buscarDoCliente(pedidoUuid);
        return PedidoPagamentoResponse.from(pedidoPagamentoService.tentarNovamente(pedidoUuid));
    }

    @POST
    @Path("/{pedidoUuid}/cancelar")
    @Perfis({Perfis.RECEPCIONISTA})
    @Operation(operationId = "cancelarPedidoPagamento",
            summary = "Cancela o pedido de pagamento",
            description = "Cancela a order no Mercado Pago quando existe `mercadoPagoOrderId` e marca o "
                    + "pedido local como CANCELADO. É idempotente para pedidos já cancelados. Pedidos "
                    + "PAGO, EXPIRADO ou ESTORNADO retornam 409.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Pedido cancelado"),
            @APIResponse(responseCode = "404", description = "Pedido não encontrado"),
            @APIResponse(responseCode = "409", description = "Pedido já finalizado")
    })
    public PedidoPagamentoResponse cancelar(
            @Parameter(description = DESCRICAO_PEDIDO_UUID, required = true)
            @PathParam("pedidoUuid") UUID pedidoUuid) {
        return PedidoPagamentoResponse.from(pedidoPagamentoService.cancelar(pedidoUuid));
    }

    @POST
    @Path("/{pedidoUuid}/simular-pagamento")
    @Perfis({Perfis.ADMINISTRADOR})
    @Operation(operationId = "simularPagamentoPedidoPagamento",
            summary = "Simula a confirmação do pagamento (fake/dev/test)",
            description = "Disponível apenas quando o gateway permite simulação (fake/dev/test). Marca o "
                    + "pedido como PAGO e registra o evento PagamentoConfirmadoEvent no outbox. É "
                    + "idempotente para pedidos já pagos; retorna 403 quando a simulação está desabilitada "
                    + "e 409 em estado inválido.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Pagamento simulado"),
            @APIResponse(responseCode = "403", description = "Simulação desabilitada no ambiente"),
            @APIResponse(responseCode = "404", description = "Pedido não encontrado"),
            @APIResponse(responseCode = "409", description = "Estado do pedido não permite simulação")
    })
    public PedidoPagamentoResponse simularPagamento(
            @Parameter(description = DESCRICAO_PEDIDO_UUID, required = true)
            @PathParam("pedidoUuid") UUID pedidoUuid) {
        return PedidoPagamentoResponse.from(pedidoPagamentoService.simularPagamento(pedidoUuid));
    }

    /** Busca o pedido e, para token de cliente, exige que o orçamento dele seja do cliente (SECURITY.md §2.2). */
    private PedidoPagamento buscarDoCliente(UUID pedidoUuid) {
        PedidoPagamento pedido = pedidoPagamentoService.buscar(pedidoUuid);
        acessoCliente.exigirDonoDoOrcamento(pedido.getOrcamentoUuid());
        return pedido;
    }
}
