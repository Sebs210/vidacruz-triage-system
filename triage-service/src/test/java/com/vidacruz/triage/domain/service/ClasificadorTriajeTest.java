package com.vidacruz.triage.domain.service;

import com.vidacruz.triage.domain.model.NivelTriaje;
import com.vidacruz.triage.domain.model.SignosVitales;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("RN-01 Clasificador de triaje")
class ClasificadorTriajeTest {

    @ParameterizedTest(name = "{0}: FC={1} PS={2} PD={3} SpO2={4} T={5} dolor={6} GCS={7} \"{8}\" → {9}")
    @CsvSource({
            "E1, 130, 180, 110, 97, 36.8, 8, 15, Dolor torácico,          CRITICO",
            "E2,  95, 150,  95, 91, 37.0, 4, 15, Dificultad para respirar, URGENTE",
            "E3,  88, 130,  85, 98, 38.2, 6, 15, Fiebre,                  URGENTE_2",
            "E4,  72, 120,  80, 99, 36.5, 2, 15, Herida por cortar,       NO_URGENTE",
            "E5,  70, 115,  75, 99, 36.4, 0, 15, Renovación de recetario, NO_URGENTE_2",
            "E6,  35,  80,  50, 85, 35.9, 0,  6, Inconsciente,            CRITICO",
    })
    @DisplayName("pacientes de referencia E1-E6")
    void clasificaPacientesDeReferencia(String caso, int fc, int ps, int pd, int spo2, String temp, int dolor, int gcs,
                                        String queja, NivelTriaje esperado) {
        SignosVitales sv = new SignosVitales(fc, ps, pd, spo2, new BigDecimal(temp), dolor, gcs);

        assertThat(ClasificadorTriaje.clasificar(sv, queja)).as(caso).isEqualTo(esperado);
    }

    @ParameterizedTest(name = "FC={0} SpO2={1} PS={2} GCS={3} → CRITICO")
    @CsvSource({
            "39, 97, 120, 15",   // FC < 40
            "121, 97, 120, 15",  // FC > 120
            "80, 89, 120, 15",   // SpO2 < 90
            "80, 97, 89, 15",    // PS < 90
            "80, 97, 120, 8",    // GCS <= 8
    })
    void limitesDeNivelCritico(int fc, int spo2, int ps, int gcs) {
        SignosVitales sv = new SignosVitales(fc, ps, 60, spo2, new BigDecimal("36.5"), 0, gcs);
        assertThat(ClasificadorTriaje.clasificar(sv, "x")).isEqualTo(NivelTriaje.CRITICO);
    }

    @ParameterizedTest(name = "SpO2={0} PS={1} T={2} GCS={3} → URGENTE")
    @CsvSource({
            "90, 120, 36.5, 15",
            "93, 120, 36.5, 15",
            "97, 90, 36.5, 15",
            "97, 100, 36.5, 15",
            "97, 120, 38.5, 15",
            "97, 120, 36.5, 9",
            "97, 120, 36.5, 13",
    })
    void limitesDeNivelUrgente(int spo2, int ps, String temp, int gcs) {
        SignosVitales sv = new SignosVitales(80, ps, 60, spo2, new BigDecimal(temp), 0, gcs);
        assertThat(ClasificadorTriaje.clasificar(sv, "x")).isEqualTo(NivelTriaje.URGENTE);
    }

    @ParameterizedTest(name = "FC={0} T={1} dolor={2} → URGENTE_2")
    @CsvSource({
            "90, 36.5, 0",
            "120, 36.5, 0",
            "80, 38.0, 0",
            "80, 38.4, 0",
            "80, 36.5, 7",
            "80, 36.5, 10",
    })
    void limitesDeNivelUrgente2(int fc, String temp, int dolor) {
        SignosVitales sv = new SignosVitales(fc, 120, 80, 97, new BigDecimal(temp), dolor, 15);
        assertThat(ClasificadorTriaje.clasificar(sv, "x")).isEqualTo(NivelTriaje.URGENTE_2);
    }

    @Test
    @DisplayName("si se cumplen condiciones de varios niveles rige el de mayor gravedad")
    void rigeElNivelMasGrave() {
        // FC 95 (nivel 3) + SpO2 91 (nivel 2) + PS 85 (nivel 1)
        SignosVitales sv = new SignosVitales(95, 85, 50, 91, new BigDecimal("38.2"), 9, 15);
        assertThat(ClasificadorTriaje.clasificar(sv, "x")).isEqualTo(NivelTriaje.CRITICO);

        // FC 95 (nivel 3) + temperatura 39 (nivel 2)
        SignosVitales sv2 = new SignosVitales(95, 120, 80, 97, new BigDecimal("39.0"), 0, 15);
        assertThat(ClasificadorTriaje.clasificar(sv2, "x")).isEqualTo(NivelTriaje.URGENTE);
    }

    @Test
    @DisplayName("la queja administrativa solo degrada a nivel 5 cuando el paciente es nivel 4")
    void quejaAdministrativaSoloAplicaANivel4() {
        SignosVitales nivel4 = new SignosVitales(70, 115, 75, 99, new BigDecimal("36.4"), 0, 15);
        SignosVitales nivel3 = new SignosVitales(100, 115, 75, 99, new BigDecimal("36.4"), 0, 15);

        assertThat(ClasificadorTriaje.clasificar(nivel4, "Vacunación")).isEqualTo(NivelTriaje.NO_URGENTE_2);
        assertThat(ClasificadorTriaje.clasificar(nivel4, "Recolección de resultados de laboratorio")).isEqualTo(NivelTriaje.NO_URGENTE_2);
        assertThat(ClasificadorTriaje.clasificar(nivel4, "DOCUMENTOS")).isEqualTo(NivelTriaje.NO_URGENTE_2);
        assertThat(ClasificadorTriaje.clasificar(nivel4, "seguimiento")).isEqualTo(NivelTriaje.NO_URGENTE_2);
        assertThat(ClasificadorTriaje.clasificar(nivel4, "Dolor de cabeza leve")).isEqualTo(NivelTriaje.NO_URGENTE);
        assertThat(ClasificadorTriaje.clasificar(nivel3, "Vacunación")).isEqualTo(NivelTriaje.URGENTE_2);
    }

    @Test
    void normalizaTildesYMayusculas() {
        assertThat(ClasificadorTriaje.normalizar("  Renovación   de RECETARIO ")).isEqualTo("renovacion de recetario");
        assertThat(ClasificadorTriaje.esQuejaAdministrativa(null)).isFalse();
        assertThat(ClasificadorTriaje.esQuejaAdministrativa("   ")).isFalse();
    }
}
