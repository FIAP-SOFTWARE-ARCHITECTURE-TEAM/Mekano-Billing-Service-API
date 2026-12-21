package com.fiap.mekano.billing.rest.messaging;

import com.fiap.mekano.billing.application.service.aviso.AvisoConfig;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@QuarkusTest
@ExtendWith(MockitoExtension.class)
class AvisoConfigValidatorTest {

    @Mock
    AvisoConfig config;

    @Test
    void aceitaNumeroComDezOuOnzeDigitosEIgnoraAusenteComGatewayFake() {
        AvisoConfigValidator validator = validator("fake");
        when(config.numeroRecepcao()).thenReturn(Optional.of("1133334444"), Optional.of("11987654321"),
                Optional.empty());

        validator.validar(null);
        validator.validar(null);
        validator.validar(null);
    }

    @Test
    void recusaNumeroForaDoFormatoOuAusenteComEvolutionReal() {
        when(config.numeroRecepcao()).thenReturn(Optional.of("+5511987654321"), Optional.of("123"),
                Optional.empty());
        AvisoConfigValidator validator = validator("evolution");

        assertThrows(IllegalStateException.class, () -> validator.validar(null));
        assertThrows(IllegalStateException.class, () -> validator.validar(null));
        assertThrows(IllegalStateException.class, () -> validator.validar(null));
    }

    private AvisoConfigValidator validator(String gateway) {
        AvisoConfigValidator validator = new AvisoConfigValidator();
        validator.config = config;
        validator.gateway = gateway;
        return validator;
    }
}
