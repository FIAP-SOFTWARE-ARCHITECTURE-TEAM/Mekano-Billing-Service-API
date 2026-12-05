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

import java.util.UUID;

// Referência legada: GET permitia admin/atendente/mecanico/cliente; aprovar/reprovar eram públicos por UUID.
// A criação do Billing não tinha equivalente legado. É apenas referência, sem enforcement neste estágio.
@RequestScoped
@Path("/orcamentos")
@Produces(MediaType.APPLICATION_JSON)
public class OrcamentoResource {

    private final OrcamentoService orcamentoService;
    private final UriInfo uriInfo;

    @Inject
    public OrcamentoResource(OrcamentoService orcamentoService, @Context UriInfo uriInfo) {
        this.orcamentoService = orcamentoService;
        this.uriInfo = uriInfo;
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response criar(@NotNull @Valid CriarOrcamentoRequest request) {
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
    @Path("/{uuid}")
    public OrcamentoResponse buscar(@PathParam("uuid") UUID uuid) {
        return OrcamentoResponse.from(orcamentoService.buscar(uuid));
    }

    @POST
    @Path("/{uuid}/aprovar")
    public OrcamentoResponse aprovar(@PathParam("uuid") UUID uuid) {
        return OrcamentoResponse.from(orcamentoService.aprovar(uuid));
    }

    @POST
    @Path("/{uuid}/reprovar")
    public OrcamentoResponse reprovar(@PathParam("uuid") UUID uuid) {
        return OrcamentoResponse.from(orcamentoService.reprovar(uuid));
    }
}
