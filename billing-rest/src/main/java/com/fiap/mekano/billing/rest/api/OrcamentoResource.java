package com.fiap.mekano.billing.rest.api;

import com.fiap.mekano.billing.application.service.orcamento.CreateOrcamentoCommand;
import com.fiap.mekano.billing.application.service.orcamento.OrcamentoService;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import com.fiap.mekano.billing.rest.api.dto.CriarAdendoRequest;
import com.fiap.mekano.billing.rest.api.dto.CriarOrcamentoRequest;
import com.fiap.mekano.billing.rest.api.dto.ItemAdendoRequest;
import com.fiap.mekano.billing.rest.api.dto.ItemOrcamentoRequest;
import com.fiap.mekano.billing.rest.api.dto.OrcamentoResponse;
import com.fiap.mekano.billing.rest.api.dto.ReprovarOrcamentoRequest;
import com.fiap.mekano.billing.rest.security.AcessoCliente;
import com.fiap.mekano.billing.rest.security.Perfis;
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

import java.util.List;
import java.util.UUID;

// Perfis por endpoint: SECURITY.md §2.2 (RN-046). O cliente só acessa o próprio orçamento (sub = clienteUuid).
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

    private static final com.fasterxml.jackson.databind.ObjectMapper OBJECT_MAPPER =
            new com.fasterxml.jackson.databind.ObjectMapper();

    private final OrcamentoService orcamentoService;
    private final AcessoCliente acessoCliente;
    private final UriInfo uriInfo;

    @Inject
    public OrcamentoResource(OrcamentoService orcamentoService, AcessoCliente acessoCliente,
                             @Context UriInfo uriInfo) {
        this.orcamentoService = orcamentoService;
        this.acessoCliente = acessoCliente;
        this.uriInfo = uriInfo;
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Perfis({Perfis.RECEPCIONISTA, Perfis.SERVICO})
    @Operation(operationId = "criarOrcamento",
            summary = "Cria um orçamento",
            description = "Cria um orçamento em PENDENTE. Quando `ordemServicoUuid` é informado, o "
                    + "orçamento é vinculado à OS, o cliente é obtido da OS (para o aviso por WhatsApp, "
                    + "RN-016, CR-010) e o orçamento recebe prazo de expiração de 72 horas.")
    @APIResponses({
            @APIResponse(responseCode = "201", description = "Orçamento criado"),
            @APIResponse(responseCode = "400", description = "Payload ou valores inválidos")
    })
    public Response criar(
            @RequestBody(description = "Dados do orçamento. O `ordemServicoUuid` é o UUID da OS no "
                    + "serviço de OS (externo ao Billing) e é opcional.")
            @NotNull @Valid CriarOrcamentoRequest request) {
        var itens = paraItens(request.itens());
        var orcamento = orcamentoService.criar(
                new CreateOrcamentoCommand(request.descricao(), itens, request.ordemServicoUuid()));
        return Response.created(uriInfo.getAbsolutePathBuilder().path(orcamento.getUuid().toString()).build())
                .entity(OrcamentoResponse.from(orcamento))
                .build();
    }

    @GET
    @Path("/{orcamentoUuid}")
    @Perfis({Perfis.RECEPCIONISTA, Perfis.MECANICO, Perfis.CLIENTE})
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
        var orcamento = orcamentoService.buscar(orcamentoUuid);
        acessoCliente.exigirDonoDoOrcamento(orcamentoUuid);
        return OrcamentoResponse.from(orcamento);
    }

    @POST
    @Path("/{orcamentoUuid}/aprovar")
    @Perfis(Perfis.CLIENTE)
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
        acessoCliente.exigirDonoDoOrcamento(orcamentoUuid);
        return OrcamentoResponse.from(orcamentoService.aprovar(orcamentoUuid));
    }

    @POST
    @Path("/{orcamentoUuid}/reprovar")
    @Perfis(Perfis.CLIENTE)
    @Operation(operationId = "reprovarOrcamento",
            summary = "Reprova um orçamento",
            description = "Muda o status do orçamento de PENDENTE para REPROVADO, com motivo opcional "
                    + "(corpo `{\"motivo\": \"...\"}`, que pode ser omitido). Repetir a operação em um "
                    + "orçamento já reprovado é idempotente; orçamentos vencidos ou em outro status "
                    + "respondem 409.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Orçamento reprovado"),
            @APIResponse(responseCode = "400", description = "Motivo acima de 255 caracteres"),
            @APIResponse(responseCode = "404", description = "Orçamento não encontrado"),
            @APIResponse(responseCode = "409", description = "Status não permite reprovação")
    })
    public OrcamentoResponse reprovar(
            @Parameter(description = DESCRICAO_ORCAMENTO_UUID, required = true)
            @PathParam("orcamentoUuid") UUID orcamentoUuid,
            @RequestBody(required = false, description = "Corpo opcional: {\"motivo\": \"...\"}",
                    content = @org.eclipse.microprofile.openapi.annotations.media.Content(
                            schema = @org.eclipse.microprofile.openapi.annotations.media.Schema(
                                    implementation = ReprovarOrcamentoRequest.class)))
            String corpo) {
        acessoCliente.exigirDonoDoOrcamento(orcamentoUuid);
        return OrcamentoResponse.from(orcamentoService.reprovar(orcamentoUuid, lerMotivo(corpo)));
    }

    // O corpo é opcional e pode vir sem Content-Type (RN-019): lido como texto e validado aqui.
    private String lerMotivo(String corpo) {
        if (corpo == null || corpo.isBlank()) {
            return null;
        }
        try {
            ReprovarOrcamentoRequest request = OBJECT_MAPPER.readValue(corpo, ReprovarOrcamentoRequest.class);
            return request == null ? null : request.motivo();
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new com.fiap.mekano.billing.domain.exception.DomainException(400, "corpo da reprovação inválido");
        }
    }

    @POST
    @Path("/{orcamentoUuid}/adendos")
    @Consumes(MediaType.APPLICATION_JSON)
    @Perfis(Perfis.MECANICO)
    @Operation(operationId = "emitirAdendo",
            summary = "Emite um adendo ao orçamento aprovado (rota proposta)",
            description = "A pedido do mecânico, emite um adendo só com os itens novos, com prazo de 72 horas "
                    + "contadas da emissão (RN-020, RN-059). O orçamento original precisa estar aprovado.")
    @APIResponses({
            @APIResponse(responseCode = "201", description = "Adendo emitido"),
            @APIResponse(responseCode = "400", description = "Payload inválido (itens exigem referenciaUuid, tipo e valorUnitario > 0)"),
            @APIResponse(responseCode = "404", description = "Orçamento original não encontrado"),
            @APIResponse(responseCode = "409", description = "Orçamento original não está aprovado")
    })
    public Response emitirAdendo(
            @Parameter(description = DESCRICAO_ORCAMENTO_UUID, required = true)
            @PathParam("orcamentoUuid") UUID orcamentoUuid,
            @NotNull @Valid CriarAdendoRequest request) {
        var adendo = orcamentoService.emitirAdendo(orcamentoUuid, request.descricao(),
                paraItensAdendo(request.itens()));
        return Response.created(uriInfo.getBaseUriBuilder().path("orcamentos").path(adendo.getUuid().toString())
                        .build())
                .entity(OrcamentoResponse.from(adendo))
                .build();
    }

    private static List<ItemOrcamento> paraItensAdendo(List<ItemAdendoRequest> itens) {
        return itens.stream()
                .map(item -> new ItemOrcamento(
                        item.descricao(),
                        new Quantidade(item.quantidade()),
                        new Dinheiro(item.valorUnitario()),
                        item.tipo(),
                        item.referenciaUuid()))
                .toList();
    }

    private static List<ItemOrcamento> paraItens(List<ItemOrcamentoRequest> itens) {
        return itens.stream()
                .map(item -> new ItemOrcamento(
                        item.descricao(),
                        new Quantidade(item.quantidade()),
                        new Dinheiro(item.valorUnitario())))
                .toList();
    }
}
