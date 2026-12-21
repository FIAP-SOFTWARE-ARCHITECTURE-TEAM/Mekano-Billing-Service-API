package com.fiap.mekano.billing.rest.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.domain.port.out.MercadoPagoGatewayPort;
import com.fiap.mekano.billing.infrastructure.mercadopago.MercadoPagoConfig;
import com.fiap.mekano.billing.rest.api.dto.MercadoPagoConfiguracaoResponse;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import com.fiap.mekano.billing.rest.security.Perfis;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

@RequestScoped
@Path("/mercado-pago")
@Produces(MediaType.APPLICATION_JSON)
public class MercadoPagoConsultaResource {

    private final MercadoPagoGatewayPort gateway;
    private final MercadoPagoConfig config;
    private final ObjectMapper objectMapper;

    @Inject
    public MercadoPagoConsultaResource(MercadoPagoGatewayPort gateway, MercadoPagoConfig config,
                                       ObjectMapper objectMapper) {
        this.gateway = gateway;
        this.config = config;
        this.objectMapper = objectMapper;
    }

    @GET
    @Path("/pos")
    @Perfis(Perfis.ADMINISTRADOR)
    @Operation(summary = "Lista caixas (POS) do vendedor",
            description = "Listagem dos caixas (POS) da conta do Mercado Pago. "
                    + "Os filtros são opcionais: sem eles, todos os caixas do vendedor são listados.")
    public JsonNode pos(
            @Parameter(description = "Filtra os resultados pelo identificador externo do caixa, "
                    + "definido pelo sistema integrador no momento de sua criação.")
            @QueryParam("external_id") String externalId,
            @Parameter(description = "Filtra os resultados pelo identificador externo da loja, "
                    + "definido pelo sistema integrador.")
            @QueryParam("external_store_id") String externalStoreId) {
        return lerJson(gateway.listarPos(externalId, externalStoreId));
    }

    @GET
    @Path("/lojas")
    @Perfis(Perfis.ADMINISTRADOR)
    @Operation(summary = "Lista lojas do vendedor cadastrado",
            description = "Listagem das lojas cadastradas na conta do Mercado Pago. "
                    + "O filtro é opcional: sem ele, todas as lojas do vendedor são listadas.")
    public JsonNode loja(
            @Parameter(description = "Filtra os resultados pelo identificador externo da loja, "
                    + "definido pelo sistema integrador.")
            @QueryParam("external_id") String externalId) {
        return lerJson(gateway.listarLojas(externalId));
    }

    @GET
    @Path("/configuracao")
    @Perfis(Perfis.ADMINISTRADOR)
    public MercadoPagoConfiguracaoResponse configuracao() {
        return new MercadoPagoConfiguracaoResponse(
                config.gateway(),
                config.accessToken().filter(valor -> !valor.isBlank()).isPresent(),
                config.userId().filter(valor -> !valor.isBlank()).orElse(null),
                config.externalPosId().filter(valor -> !valor.isBlank()).orElse(null),
                config.notificationUrl().filter(valor -> !valor.isBlank()).orElse(null),
                config.webhookSecret().filter(valor -> !valor.isBlank()).isPresent(),
                gateway.permiteSimulacao());
    }

    private JsonNode lerJson(String json) {
        if (json == null || json.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException exception) {
            return objectMapper.getNodeFactory().textNode(json);
        }
    }
}
