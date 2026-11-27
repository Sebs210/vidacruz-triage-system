package com.vidacruz.triage.infrastructure.web.dto;

import jakarta.validation.constraints.NotBlank;

/** Cuerpo de PATCH /triage/pacientes/{id}/estado. El valor se valida contra {@code EstadoPaciente} en el controlador. */
public record CambiarEstadoRequest(@NotBlank(message = "el estado es obligatorio") String estado) {
}
