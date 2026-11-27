package com.vidacruz.triage.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.vidacruz.triage.application.port.in.RegistrarPacienteUseCase.ComandoRegistrarPaciente;
import com.vidacruz.triage.domain.model.SignosVitales;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Cuerpo de POST /triage/pacientes. Rangos según "Validaciones de datos (RF-01)". */
public record RegistrarPacienteRequest(
        @NotBlank(message = "el nombre completo es obligatorio")
        @Size(min = 3, max = 100, message = "el nombre completo debe tener entre 3 y 100 caracteres")
        String nombreCompleto,

        @NotNull(message = "la edad es obligatoria")
        @Min(value = 0, message = "la edad mínima es 0 años")
        @Max(value = 120, message = "la edad máxima es 120 años")
        Integer edad,

        @NotNull(message = "la frecuencia cardíaca es obligatoria")
        @Min(value = 20, message = "la frecuencia cardíaca mínima es 20 bpm")
        @Max(value = 250, message = "la frecuencia cardíaca máxima es 250 bpm")
        Integer frecuenciaCardiaca,

        @NotNull(message = "la presión sistólica es obligatoria")
        @Min(value = 60, message = "la presión sistólica mínima es 60 mmHg")
        @Max(value = 260, message = "la presión sistólica máxima es 260 mmHg")
        Integer presionSistolica,

        @NotNull(message = "la presión diastólica es obligatoria")
        @Min(value = 30, message = "la presión diastólica mínima es 30 mmHg")
        @Max(value = 160, message = "la presión diastólica máxima es 160 mmHg")
        Integer presionDiastolica,

        @NotNull(message = "la SpO2 es obligatoria")
        @Min(value = 70, message = "la SpO2 mínima es 70 %")
        @Max(value = 100, message = "la SpO2 máxima es 100 %")
        Integer spo2,

        @NotNull(message = "la temperatura es obligatoria")
        @DecimalMin(value = "34.0", message = "la temperatura mínima es 34.0 °C")
        @DecimalMax(value = "42.0", message = "la temperatura máxima es 42.0 °C")
        @Digits(integer = 2, fraction = 1, message = "la temperatura admite un decimal (ej. 38.2)")
        BigDecimal temperatura,

        @NotNull(message = "el dolor es obligatorio")
        @Min(value = 0, message = "el dolor mínimo es 0")
        @Max(value = 10, message = "el dolor máximo es 10")
        Integer dolor,

        @NotNull(message = "el GCS es obligatorio")
        @Min(value = 3, message = "el GCS mínimo es 3")
        @Max(value = 15, message = "el GCS máximo es 15")
        Integer gcs,

        @NotBlank(message = "la queja principal es obligatoria")
        @Size(max = 500, message = "la queja principal no puede superar 500 caracteres")
        String quejaPrincipal) {

    /** Regla cruzada: la diastólica siempre debe ser menor que la sistólica. */
    @JsonIgnore
    @AssertTrue(message = "la presión diastólica debe ser menor que la presión sistólica")
    public boolean isPresionDiastolicaMenorQueSistolica() {
        return presionDiastolica == null || presionSistolica == null || presionDiastolica < presionSistolica;
    }

    public ComandoRegistrarPaciente aComando() {
        SignosVitales sv = new SignosVitales(frecuenciaCardiaca, presionSistolica, presionDiastolica, spo2, temperatura, dolor, gcs);
        return new ComandoRegistrarPaciente(nombreCompleto, edad, sv, quejaPrincipal);
    }
}
