package com.fiap.mekano.billing.application.service.aviso;

import com.fiap.mekano.billing.domain.model.AvisoWhatsapp;
import com.fiap.mekano.billing.domain.model.DestinatarioAviso;
import com.fiap.mekano.billing.domain.model.StatusAviso;
import com.fiap.mekano.billing.domain.port.out.AlertaFalhaPort;
import com.fiap.mekano.billing.domain.port.out.AvisoWhatsappRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.ClienteContatoPort;
import com.fiap.mekano.billing.domain.port.out.EvolutionApiPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AvisoWhatsappServiceTest {

    static final Instant AGORA = Instant.parse("2026-12-20T12:00:00Z");
    static final LocalDateTime AGORA_LOCAL = LocalDateTime.ofInstant(AGORA, ZoneOffset.UTC);

    @Mock
    AvisoWhatsappRepositoryPort repository;

    @Mock
    ClienteContatoPort contato;

    @Mock
    EvolutionApiPort evolution;

    @Mock
    AlertaFalhaPort alerta;

    @Mock
    AvisoConfig config;

    AvisoWhatsappService service;

    @BeforeEach
    void setUp() {
        service = new AvisoWhatsappService(repository, contato, evolution, alerta, config,
                Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    @Test
    void registraAvisoAoClienteUmaVezPorEventoEDestinatario() {
        UUID eventId = UUID.randomUUID();
        UUID os = UUID.randomUUID();
        UUID cliente = UUID.randomUUID();
        when(repository.findByEventIdAndDestinatario(eventId, DestinatarioAviso.CLIENTE)).thenReturn(Optional.empty());

        service.avisarCliente(eventId, "OrcamentoGerado", os, cliente, "texto");

        ArgumentCaptor<AvisoWhatsapp> salvo = ArgumentCaptor.forClass(AvisoWhatsapp.class);
        verify(repository).save(salvo.capture());
        assertEquals(StatusAviso.PENDENTE, salvo.getValue().getStatus());
        assertEquals(DestinatarioAviso.CLIENTE, salvo.getValue().getDestinatario());
        assertEquals(cliente, salvo.getValue().getClienteUuid());
    }

    @Test
    void avisoJaRegistradoOuSemClienteNaoDuplica() {
        UUID eventId = UUID.randomUUID();
        UUID os = UUID.randomUUID();
        when(repository.findByEventIdAndDestinatario(eventId, DestinatarioAviso.RECEPCAO))
                .thenReturn(Optional.of(aviso(DestinatarioAviso.RECEPCAO)));

        service.avisarRecepcao(eventId, "PagamentoRecusadoOuExpirado", os, "texto");
        service.avisarCliente(UUID.randomUUID(), "OrcamentoGerado", os, null, "texto");

        verify(repository, never()).save(any());
    }

    @Test
    void enviaAoClienteComDdi55ConsultandoOTelefoneNoRegistry() {
        AvisoWhatsapp aviso = aviso(DestinatarioAviso.CLIENTE);
        when(config.loteMaximo()).thenReturn(20);
        when(repository.findParaEnvioForUpdate(AGORA_LOCAL, 20)).thenReturn(List.of(aviso));
        when(contato.buscarTelefone(aviso.getClienteUuid())).thenReturn(Optional.of("11987654321"));

        assertEquals(1, service.processarAvisos());

        verify(evolution).enviarTexto("5511987654321", "Mekano: teste");
        assertEquals(StatusAviso.ENVIADO, aviso.getStatus());
        verify(repository).save(aviso);
    }

    @Test
    void enviaARecepcaoComONumeroConfigurado() {
        AvisoWhatsapp aviso = aviso(DestinatarioAviso.RECEPCAO);
        when(config.loteMaximo()).thenReturn(20);
        when(repository.findParaEnvioForUpdate(AGORA_LOCAL, 20)).thenReturn(List.of(aviso));
        when(config.numeroRecepcao()).thenReturn(Optional.of("1133334444"));

        service.processarAvisos();

        verify(evolution).enviarTexto("551133334444", "Mekano: teste");
        verifyNoInteractions(contato);
    }

    @Test
    void falhaDeEnvioNaoPropagaAgendaReenvioESemTelefoneNoErro() {
        AvisoWhatsapp aviso = aviso(DestinatarioAviso.CLIENTE);
        when(config.loteMaximo()).thenReturn(20);
        when(config.intervalosReenvio()).thenReturn(intervalos());
        when(repository.findParaEnvioForUpdate(AGORA_LOCAL, 20)).thenReturn(List.of(aviso));
        when(contato.buscarTelefone(aviso.getClienteUuid())).thenReturn(Optional.of("11987654321"));
        doThrow(new RuntimeException("falha para 5511987654321")).when(evolution).enviarTexto(anyString(), anyString());

        service.processarAvisos();

        assertEquals(StatusAviso.FALHA, aviso.getStatus());
        assertEquals(AGORA_LOCAL.plusMinutes(1), aviso.getProximaTentativaEm());
        assertFalse(aviso.getUltimoErro().contains("5511987654321"));
        verify(repository).save(aviso);
        verifyNoInteractions(alerta);
    }

    @Test
    void falhaAoConsultarORegistryOuTelefoneForaDoFormatoContaComoFalha() {
        AvisoWhatsapp semTelefone = aviso(DestinatarioAviso.CLIENTE);
        AvisoWhatsapp invalido = aviso(DestinatarioAviso.CLIENTE);
        when(config.loteMaximo()).thenReturn(20);
        when(config.intervalosReenvio()).thenReturn(intervalos());
        when(repository.findParaEnvioForUpdate(AGORA_LOCAL, 20)).thenReturn(List.of(semTelefone, invalido));
        when(contato.buscarTelefone(semTelefone.getClienteUuid())).thenReturn(Optional.empty());
        when(contato.buscarTelefone(invalido.getClienteUuid())).thenReturn(Optional.of("5511987654321"));

        service.processarAvisos();

        assertEquals(StatusAviso.FALHA, semTelefone.getStatus());
        assertEquals(StatusAviso.FALHA, invalido.getStatus());
        verify(evolution, never()).enviarTexto(anyString(), anyString());
    }

    @Test
    void numeroDaRecepcaoAusenteContaComoFalha() {
        AvisoWhatsapp aviso = aviso(DestinatarioAviso.RECEPCAO);
        when(config.loteMaximo()).thenReturn(20);
        when(config.intervalosReenvio()).thenReturn(intervalos());
        when(config.numeroRecepcao()).thenReturn(Optional.empty());
        when(repository.findParaEnvioForUpdate(AGORA_LOCAL, 20)).thenReturn(List.of(aviso));

        service.processarAvisos();

        assertEquals(StatusAviso.FALHA, aviso.getStatus());
    }

    @Test
    void terceiroReenvioComFalhaViraDefinitivoEGeraAlerta() {
        AvisoWhatsapp aviso = AvisoWhatsapp.reconstituir(UUID.randomUUID(), UUID.randomUUID(), "OrcamentoGerado",
                UUID.randomUUID(), UUID.randomUUID(), DestinatarioAviso.CLIENTE, "Mekano: teste", StatusAviso.FALHA,
                2, "erro", AGORA_LOCAL.minusMinutes(1), AGORA_LOCAL.minusHours(1), null);
        when(config.loteMaximo()).thenReturn(20);
        when(config.intervalosReenvio()).thenReturn(intervalos());
        when(repository.findParaEnvioForUpdate(AGORA_LOCAL, 20)).thenReturn(List.of(aviso));
        when(contato.buscarTelefone(aviso.getClienteUuid())).thenReturn(Optional.of("11987654321"));
        doThrow(new IllegalStateException("fora do ar")).when(evolution).enviarTexto(anyString(), anyString());

        service.processarAvisos();

        assertEquals(StatusAviso.FALHA_DEFINITIVA, aviso.getStatus());
        assertEquals(3, aviso.getTentativas());
        verify(alerta).falhaDefinitivaAviso("OrcamentoGerado");
    }

    private List<Duration> intervalos() {
        return List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15));
    }

    private AvisoWhatsapp aviso(DestinatarioAviso destinatario) {
        return AvisoWhatsapp.criar(UUID.randomUUID(), "OrcamentoGerado", UUID.randomUUID(),
                destinatario == DestinatarioAviso.CLIENTE ? UUID.randomUUID() : null, destinatario,
                "Mekano: teste", AGORA_LOCAL.minusMinutes(2));
    }
}
