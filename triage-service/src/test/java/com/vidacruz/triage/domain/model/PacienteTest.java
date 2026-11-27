package com.vidacruz.triage.domain.model;

import com.vidacruz.triage.domain.exception.TransicionInvalidaException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("RF-02 / RN-02 / RN-03 Paciente")
class PacienteTest {

    private static final Instant T0 = Instant.parse("2026-11-27T10:00:00Z");

    private static Paciente registrado() {
        SignosVitales sv = new SignosVitales(72, 120, 80, 99, new BigDecimal("36.5"), 2, 15);
        return Paciente.registrar(UUID.randomUUID(), "Ana Pérez", 30, sv, "Herida por cortar", NivelTriaje.NO_URGENTE, 60, T0);
    }

    @Test
    void registroInicialQuedaEnEstadoRegistradoSinEscalar() {
        Paciente p = registrado();

        assertThat(p.estado()).isEqualTo(EstadoPaciente.REGISTRADO);
        assertThat(p.escalado()).isFalse();
        assertThat(p.fechaRegistro()).isEqualTo(T0);
        assertThat(p.fechaEstadoActual()).isEqualTo(T0);
        assertThat(p.fechaPrimeraConsulta()).isNull();
    }

    @ParameterizedTest(name = "{0} → {1} es válida")
    @CsvSource({"REGISTRADO, EN_CONSULTA", "REGISTRADO, ALTA", "EN_CONSULTA, ALTA"})
    void transicionesValidas(EstadoPaciente origen, EstadoPaciente destino) {
        assertThat(origen.puedeTransicionarA(destino)).isTrue();
    }

    @ParameterizedTest(name = "{0} → {1} es inválida")
    @CsvSource({
            "ALTA, EN_CONSULTA", "ALTA, REGISTRADO", "ALTA, ALTA",
            "EN_CONSULTA, REGISTRADO", "EN_CONSULTA, EN_CONSULTA",
            "REGISTRADO, REGISTRADO"})
    void transicionesInvalidas(EstadoPaciente origen, EstadoPaciente destino) {
        assertThat(origen.puedeTransicionarA(destino)).isFalse();
    }

    @Test
    void entrarAConsultaFijaLaPrimeraConsultaUnaSolaVez() {
        Paciente p = registrado();
        Instant t1 = T0.plus(Duration.ofMinutes(12));

        Paciente enConsulta = p.transicionarA(EstadoPaciente.EN_CONSULTA, t1);

        assertThat(enConsulta.estado()).isEqualTo(EstadoPaciente.EN_CONSULTA);
        assertThat(enConsulta.fechaPrimeraConsulta()).isEqualTo(t1);
        assertThat(enConsulta.fechaEstadoActual()).isEqualTo(t1);
        assertThat(enConsulta.tiempoEnEstadoActual(t1.plusSeconds(90))).isEqualTo(Duration.ofSeconds(90));

        Paciente alta = enConsulta.transicionarA(EstadoPaciente.ALTA, t1.plusSeconds(600));
        assertThat(alta.fechaPrimeraConsulta()).isEqualTo(t1);
    }

    @Test
    void altaNoPuedeVolverAConsulta() {
        Paciente alta = registrado().transicionarA(EstadoPaciente.ALTA, T0.plusSeconds(60));

        assertThatThrownBy(() -> alta.transicionarA(EstadoPaciente.EN_CONSULTA, T0.plusSeconds(120)))
                .isInstanceOf(TransicionInvalidaException.class)
                .hasMessageContaining("ALTA → EN_CONSULTA");
    }

    @Test
    void candidatoAEscalamientoSoloSiRegistradoNoEscaladoYSlaVencido() {
        Paciente p = registrado(); // SLA 60 min
        Instant antesDelSla = T0.plus(Duration.ofMinutes(59));
        Instant justoEnSla = T0.plus(Duration.ofMinutes(60));

        assertThat(p.limiteSla()).isEqualTo(justoEnSla);
        assertThat(p.esCandidatoAEscalamiento(antesDelSla)).isFalse();
        assertThat(p.esCandidatoAEscalamiento(justoEnSla)).isTrue();

        assertThat(p.conEscalado(justoEnSla).esCandidatoAEscalamiento(justoEnSla.plusSeconds(1))).isFalse();
        assertThat(p.transicionarA(EstadoPaciente.EN_CONSULTA, antesDelSla).esCandidatoAEscalamiento(justoEnSla)).isFalse();
        assertThat(p.transicionarA(EstadoPaciente.ALTA, antesDelSla).esCandidatoAEscalamiento(justoEnSla)).isFalse();
    }

    @Test
    void elEscalamientoNoCambiaElEstadoClinico() {
        Paciente escalado = registrado().conEscalado(T0.plus(Duration.ofMinutes(61)));

        assertThat(escalado.estado()).isEqualTo(EstadoPaciente.REGISTRADO);
        assertThat(escalado.escalado()).isTrue();
        assertThat(escalado.fechaEscalado()).isEqualTo(T0.plus(Duration.ofMinutes(61)));
        // sigue pudiendo entrar a consulta y conserva el flag
        assertThat(escalado.transicionarA(EstadoPaciente.EN_CONSULTA, T0.plus(Duration.ofMinutes(70))).escalado()).isTrue();
    }
}
