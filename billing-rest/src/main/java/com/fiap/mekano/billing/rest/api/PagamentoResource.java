package com.fiap.mekano.billing.rest.api;

import com.fiap.mekano.billing.application.service.pagamento.PagamentoService;
import com.fiap.mekano.billing.rest.api.dto.ConfirmarPagamentoRequest;
import com.fiap.mekano.billing.rest.api.dto.IniciarPagamentoRequest;
import com.fiap.mekano.billing.rest.api.dto.PagamentoResponse;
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
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.UriInfo;

import java.util.UUID;

// Referência legada: confirmar pagamento usava admin/financeiro (OrdemDeServicoResource.confirmarPagamento;
// AGENTS.md registra a mesma política para PaymentResource). Apenas referência, sem identidade ou enforcement.
@RequestScoped
@Path("/pagamentos")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class PagamentoResource {

    private final PagamentoService pagamentoService;
    private final UriInfo uriInfo;

    @Inject
    public PagamentoResource(PagamentoService pagamentoService, @Context UriInfo uriInfo) {
        this.pagamentoService = pagamentoService;
        this.uriInfo = uriInfo;
    }

    @POST
    public Response iniciar(@NotNull @Valid IniciarPagamentoRequest request) {
        var pagamento = pagamentoService.iniciar(request.orcamentoUuid());
        return Response.created(uriInfo.getAbsolutePathBuilder().path(pagamento.getUuid().toString()).build())
                .entity(PagamentoResponse.from(pagamento))
                .build();
    }

    @GET
    @Path("/{uuid}")
    public PagamentoResponse buscar(@PathParam("uuid") UUID uuid) {
        return PagamentoResponse.from(pagamentoService.buscar(uuid));
    }

    @POST
    @Path("/{uuid}/confirmar")
    public PagamentoResponse confirmar(@PathParam("uuid") UUID uuid,
                                       @NotNull @Valid ConfirmarPagamentoRequest request) {
        return PagamentoResponse.from(pagamentoService.confirmar(uuid, request.referenciaExterna()));
    }
}
