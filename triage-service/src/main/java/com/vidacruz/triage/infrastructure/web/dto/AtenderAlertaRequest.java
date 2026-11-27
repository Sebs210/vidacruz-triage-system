package com.vidacruz.triage.infrastructure.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AtenderAlertaRequest(
        @NotBlank(message = "atendidaPor es obligatorio")
        @Size(max = 100, message = "atendidaPor no puede superar 100 caracteres")
        String atendidaPor) {
}
