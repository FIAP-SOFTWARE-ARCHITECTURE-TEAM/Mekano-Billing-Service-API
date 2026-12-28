package com.fiap.mekano.billing.infrastructure.auth;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

/** Login de serviço do Mekano-Serverless: {@code POST /auth/token/servico} (API_CONTRACTS §10.2, proposto). */
@RegisterRestClient(configKey = "auth")
@Path("/auth/token/servico")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public interface AuthServicoRestClient {

    @POST
    TokenServicoResponse login(LoginServicoRequest request);

    record LoginServicoRequest(String identificador, String segredo) {
    }

    record TokenServicoResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("token_type") String tokenType,
            @JsonProperty("expires_in") Long expiresIn) {
    }
}
