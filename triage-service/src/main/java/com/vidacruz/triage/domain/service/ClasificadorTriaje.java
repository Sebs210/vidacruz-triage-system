package com.vidacruz.triage.domain.service;

import com.vidacruz.triage.domain.model.NivelTriaje;
import com.vidacruz.triage.domain.model.SignosVitales;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Implementa la RN-01. Las condiciones se evalúan en orden de gravedad y la primera que se cumple determina
 * el nivel; por construcción, si se cumplen condiciones de varios niveles rige el de mayor gravedad.
 */
public final class ClasificadorTriaje {

    /** Quejas administrativas que degradan un nivel 4 a nivel 5 (Datos de Referencia). */
    public static final List<String> QUEJAS_ADMINISTRATIVAS = List.of(
            "documentos",
            "recoleccion de resultados",
            "renovacion de recetario",
            "vacunacion",
            "seguimiento");

    private ClasificadorTriaje() {
    }

    public static NivelTriaje clasificar(SignosVitales sv, String quejaPrincipal) {
        if (esCritico(sv)) {
            return NivelTriaje.CRITICO;
        }
        if (esUrgente(sv)) {
            return NivelTriaje.URGENTE;
        }
        if (esUrgente2(sv)) {
            return NivelTriaje.URGENTE_2;
        }
        return esQuejaAdministrativa(quejaPrincipal) ? NivelTriaje.NO_URGENTE_2 : NivelTriaje.NO_URGENTE;
    }

    /** Nivel 1: FC < 40 o FC > 120, o SpO2 < 90, o P. sistólica < 90, o GCS ≤ 8. */
    private static boolean esCritico(SignosVitales sv) {
        return sv.frecuenciaCardiaca() < 40
                || sv.frecuenciaCardiaca() > 120
                || sv.spo2() < 90
                || sv.presionSistolica() < 90
                || sv.gcs() <= 8;
    }

    /** Nivel 2: 90 ≤ SpO2 ≤ 93, o 90 ≤ P. sistólica ≤ 100, o Temperatura ≥ 38.5, o 9 ≤ GCS ≤ 13. */
    private static boolean esUrgente(SignosVitales sv) {
        return entre(sv.spo2(), 90, 93)
                || entre(sv.presionSistolica(), 90, 100)
                || sv.temperaturaMayorOIgual(38.5)
                || entre(sv.gcs(), 9, 13);
    }

    /** Nivel 3: 90 ≤ FC ≤ 120, o 38.0 ≤ Temperatura < 38.5, o Dolor ≥ 7. */
    private static boolean esUrgente2(SignosVitales sv) {
        return entre(sv.frecuenciaCardiaca(), 90, 120)
                || (sv.temperaturaMayorOIgual(38.0) && sv.temperaturaMenor(38.5))
                || sv.dolor() >= 7;
    }

    public static boolean esQuejaAdministrativa(String quejaPrincipal) {
        if (quejaPrincipal == null || quejaPrincipal.isBlank()) {
            return false;
        }
        String normalizada = normalizar(quejaPrincipal);
        return QUEJAS_ADMINISTRATIVAS.stream().anyMatch(normalizada::contains);
    }

    private static boolean entre(int valor, int min, int max) {
        return valor >= min && valor <= max;
    }

    /** Minúsculas, sin tildes y con espacios colapsados: "Renovación de recetario" → "renovacion de recetario". */
    static String normalizar(String texto) {
        String sinAcentos = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinAcentos.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
    }
}
