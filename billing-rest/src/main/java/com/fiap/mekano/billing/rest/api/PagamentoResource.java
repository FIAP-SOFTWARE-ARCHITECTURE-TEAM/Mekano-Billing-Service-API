package com.fiap.mekano.billing.rest.api;

import com.fiap.mekano.billing.application.service.pagamento.PagamentoService;
import com.fiap.mekano.billing.rest.api.dto.ConfirmarPagamentoRequest;
import com.fiap.mekano.billing.rest.api.dto.IniciarPagamentoRequest;
import com.fiap.mekano.billing.rest.api.dto.PagamentoResponse;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import com.fiap.mekano.billing.rest.security.AcessoCliente;
import com.fiap.mekano.billing.rest.security.Perfis;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.UriInfo;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.UUID;

// Perfis por endpoint: SECURITY.md §2.2 (RN-046). A recepção opera o pagamento manual; o cliente só consulta o próprio.
@RequestScoped
@Path("/pagamentos")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Pagamentos",
        description = "Fluxo manual de pagamento (sem Mercado Pago). O `pagamentoUuid` é o UUID interno "
                + "do pagamento neste serviço, diferente do UUID do orçamento.")
public class PagamentoResource {

    private static final String DESCRICAO_PAGAMENTO_UUID =
            "UUID interno do pagamento no Billing (campo `uuid` retornado ao iniciar o pagamento). "
                    + "Não é o UUID do orçamento.";

    private final PagamentoService pagamentoService;
    private final AcessoCliente acessoCliente;
    private final UriInfo uriInfo;

    @Inject
    public PagamentoResource(PagamentoService pagamentoService, AcessoCliente acessoCliente,
                             @Context UriInfo uriInfo) {
        this.pagamentoService = pagamentoService;
        this.acessoCliente = acessoCliente;
        this.uriInfo = uriInfo;
    }

    @POST
    @Perfis(Perfis.RECEPCIONISTA)
    @Operation(operationId = "iniciarPagamento",
            summary = "Inicia um pagamento manual para um orçamento aprovado",
            description = "Cria um pagamento em AGUARDANDO_PAGAMENTO para o orçamento informado. É "
                    + "idempotente por orçamento: se já existir pagamento, retorna o existente.")
    @APIResponses({
            @APIResponse(responseCode = "201", description = "Pagamento criado"),
            @APIResponse(responseCode = "404", description = "Orçamento não encontrado"),
            @APIResponse(responseCode = "409", description = "Orçamento não está APROVADO")
    })
    public Response iniciar(
            @RequestBody(description = "Orçamento que será pago. O `orcamentoUuid` é o UUID interno "
                    + "do orçamento no Billing.")
            @NotNull @Valid IniciarPagamentoRequest request) {
        var pagamento = pagamentoService.iniciar(request.orcamentoUuid());
        return Response.created(uriInfo.getAbsolutePathBuilder().path(pagamento.getUuid().toString()).build())
                .entity(PagamentoResponse.from(pagamento))
                .build();
    }

    @GET
    @Path("/{pagamentoUuid}")
    @Perfis({Perfis.RECEPCIONISTA, Perfis.CLIENTE})
    @Operation(operationId = "buscarPagamento",
            summary = "Consulta um pagamento pelo UUID interno",
            description = "Retorna o pagamento usando o UUID interno do Billing. Não aceita o UUID "
                    + "do orçamento.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Pagamento encontrado"),
            @APIResponse(responseCode = "404", description = "Pagamento não encontrado")
    })
    public PagamentoResponse buscar(
            @Parameter(description = DESCRICAO_PAGAMENTO_UUID, required = true)
            @PathParam("pagamentoUuid") UUID pagamentoUuid) {
        var pagamento = pagamentoService.buscar(pagamentoUuid);
        acessoCliente.exigirDonoDoOrcamento(pagamento.getOrcamentoUuid());
        return PagamentoResponse.from(pagamento);
    }

    @POST
    @Path("/{pagamentoUuid}/confirmar")
    @Perfis(Perfis.RECEPCIONISTA)
    @Operation(operationId = "confirmarPagamento",
            summary = "Confirma um pagamento manual",
            description = "Confirma o pagamento em AGUARDANDO_PAGAMENTO e registra o evento no outbox. "
                    + "Repetir com a mesma referência externa é idempotente; referência divergente ou "
                    + "status inválido retorna 409.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Pagamento confirmado"),
            @APIResponse(responseCode = "404", description = "Pagamento não encontrado"),
            @APIResponse(responseCode = "409",
                    description = "Pagamento já confirmado com outra referência ou status inválido"),
            @APIResponse(responseCode = "400", description = "Referência externa não informada")
    })
    public PagamentoResponse confirmar(
            @Parameter(description = DESCRICAO_PAGAMENTO_UUID, required = true)
            @PathParam("pagamentoUuid") UUID pagamentoUuid,
            @RequestBody(description = "Referência externa do pagamento (por exemplo, ID da transação "
                    + "no meio de pagamento usado manualmente).")
            @NotNull @Valid ConfirmarPagamentoRequest request) {
        return PagamentoResponse.from(pagamentoService.confirmar(pagamentoUuid, request.referenciaExterna()));
    }
}
