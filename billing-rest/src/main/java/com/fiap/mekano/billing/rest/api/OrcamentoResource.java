package com.fiap.mekano.billing.rest.api;

import com.fiap.mekano.billing.application.service.orcamento.CreateOrcamentoCommand;
import com.fiap.mekano.billing.application.service.orcamento.OrcamentoService;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import com.fiap.mekano.billing.rest.api.dto.CriarOrcamentoRequest;
import com.fiap.mekano.billing.rest.api.dto.OrcamentoResponse;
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
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.UUID;

// Referência legada: GET permitia admin/atendente/mecanico/cliente; aprovar/reprovar eram públicos por UUID.
// A criação do Billing não tinha equivalente legado. É apenas referência, sem enforcement neste estágio.
@RequestScoped
@Path("/orcamentos")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Orçamentos",
        description = "Orçamentos do Billing. O `orcamentoUuid` é sempre o UUID interno do orçamento "
                + "neste serviço, diferente do UUID da OS e do UUID do pedido de pagamento.")
public class OrcamentoResource {

    private static final String DESCRICAO_ORCAMENTO_UUID =
            "UUID interno do orçamento no Billing (campo `uuid` retornado na criação). "
                    + "Não é o UUID da OS nem o UUID do pedido de pagamento.";

    private final OrcamentoService orcamentoService;
    private final UriInfo uriInfo;

    @Inject
    public OrcamentoResource(OrcamentoService orcamentoService, @Context UriInfo uriInfo) {
        this.orcamentoService = orcamentoService;
        this.uriInfo = uriInfo;
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(operationId = "criarOrcamento",
            summary = "Cria um orçamento",
            description = "Cria um orçamento em PENDENTE. Quando `ordemServicoUuid` é informado, o "
                    + "orçamento é vinculado à OS e recebe prazo de expiração de 72 horas.")
    @APIResponses({
            @APIResponse(responseCode = "201", description = "Orçamento criado"),
            @APIResponse(responseCode = "400", description = "Payload inválido"),
            @APIResponse(responseCode = "422", description = "Regra de domínio violada")
    })
    public Response criar(
            @RequestBody(description = "Dados do orçamento. O `ordemServicoUuid` é o UUID da OS no "
                    + "serviço de OS (externo ao Billing) e é opcional.")
            @NotNull @Valid CriarOrcamentoRequest request) {
        var itens = request.itens().stream()
                .map(item -> new ItemOrcamento(
                        item.descricao(),
                        new Quantidade(item.quantidade()),
                        new Dinheiro(item.valorUnitario())))
                .toList();
        var orcamento = orcamentoService.criar(
                new CreateOrcamentoCommand(request.descricao(), itens, request.ordemServicoUuid()));
        return Response.created(uriInfo.getAbsolutePathBuilder().path(orcamento.getUuid().toString()).build())
                .entity(OrcamentoResponse.from(orcamento))
                .build();
    }

    @GET
    @Path("/{orcamentoUuid}")
    @Operation(operationId = "buscarOrcamento",
            summary = "Consulta um orçamento pelo UUID interno",
            description = "Retorna o orçamento usando o UUID interno do Billing. Não aceita o UUID da OS.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Orçamento encontrado"),
            @APIResponse(responseCode = "404", description = "Orçamento não encontrado")
    })
    public OrcamentoResponse buscar(
            @Parameter(description = DESCRICAO_ORCAMENTO_UUID, required = true)
            @PathParam("orcamentoUuid") UUID orcamentoUuid) {
        return OrcamentoResponse.from(orcamentoService.buscar(orcamentoUuid));
    }

    @POST
    @Path("/{orcamentoUuid}/aprovar")
    @Operation(operationId = "aprovarOrcamento",
            summary = "Aprova um orçamento",
            description = "Muda o status do orçamento de PENDENTE para APROVADO. Repetir a operação "
                    + "em um orçamento já aprovado é idempotente; orçamentos vencidos ou em outro "
                    + "status são rejeitados.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Orçamento aprovado"),
            @APIResponse(responseCode = "404", description = "Orçamento não encontrado"),
            @APIResponse(responseCode = "409", description = "Status não permite aprovação")
    })
    public OrcamentoResponse aprovar(
            @Parameter(description = DESCRICAO_ORCAMENTO_UUID, required = true)
            @PathParam("orcamentoUuid") UUID orcamentoUuid) {
        return OrcamentoResponse.from(orcamentoService.aprovar(orcamentoUuid));
    }

    @POST
    @Path("/{orcamentoUuid}/reprovar")
    @Operation(operationId = "reprovarOrcamento",
            summary = "Reprova um orçamento",
            description = "Muda o status do orçamento de PENDENTE para REPROVADO. Repetir a operação "
                    + "em um orçamento já reprovado é idempotente; orçamentos vencidos ou em outro "
                    + "status são rejeitados.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Orçamento reprovado"),
            @APIResponse(responseCode = "404", description = "Orçamento não encontrado"),
            @APIResponse(responseCode = "409", description = "Status não permite reprovação")
    })
    public OrcamentoResponse reprovar(
            @Parameter(description = DESCRICAO_ORCAMENTO_UUID, required = true)
            @PathParam("orcamentoUuid") UUID orcamentoUuid) {
        return OrcamentoResponse.from(orcamentoService.reprovar(orcamentoUuid));
    }
}
