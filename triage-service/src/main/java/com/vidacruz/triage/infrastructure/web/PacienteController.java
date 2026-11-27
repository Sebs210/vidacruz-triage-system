package com.vidacruz.triage.infrastructure.web;

import com.vidacruz.triage.application.port.in.CambiarEstadoUseCase;
import com.vidacruz.triage.application.port.in.ConsultarPacienteUseCase;
import com.vidacruz.triage.application.port.in.RegistrarPacienteUseCase;
import com.vidacruz.triage.domain.model.EstadoPaciente;
import com.vidacruz.triage.infrastructure.web.dto.CambiarEstadoRequest;
import com.vidacruz.triage.infrastructure.web.dto.PacienteResponse;
import com.vidacruz.triage.infrastructure.web.dto.RegistrarPacienteRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Clock;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequestMapping("/triage/pacientes")
class PacienteController {

    private final RegistrarPacienteUseCase registrarPaciente;
    private final CambiarEstadoUseCase cambiarEstado;
    private final ConsultarPacienteUseCase consultarPaciente;
    private final Clock clock;

    PacienteController(RegistrarPacienteUseCase registrarPaciente,
                       CambiarEstadoUseCase cambiarEstado,
                       ConsultarPacienteUseCase consultarPaciente,
                       Clock clock) {
        this.registrarPaciente = registrarPaciente;
        this.cambiarEstado = cambiarEstado;
        this.consultarPaciente = consultarPaciente;
        this.clock = clock;
    }

    /** RF-01 */
    @PostMapping
    Mono<ResponseEntity<PacienteResponse>> registrar(@Valid @RequestBody RegistrarPacienteRequest request) {
        return registrarPaciente.registrar(request.aComando())
                .map(p -> ResponseEntity.created(URI.create("/triage/pacientes/" + p.id()))
                        .body(PacienteResponse.desde(p, clock.instant())));
    }

    /** RF-02 */
    @PatchMapping("/{id}/estado")
    Mono<PacienteResponse> cambiarEstado(@PathVariable UUID id, @Valid @RequestBody CambiarEstadoRequest request) {
        return Mono.fromSupplier(() -> parsearEstado(request.estado()))
                .flatMap(estado -> cambiarEstado.cambiarEstado(id, estado))
                .map(p -> PacienteResponse.desde(p, clock.instant()));
    }

    /** RF-02 */
    @GetMapping("/{id}")
    Mono<PacienteResponse> consultar(@PathVariable UUID id) {
        return consultarPaciente.consultar(id).map(d -> PacienteResponse.desde(d, clock.instant()));
    }

    private static EstadoPaciente parsearEstado(String valor) {
        try {
            return EstadoPaciente.valueOf(valor.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ServerWebInputException("Estado '" + valor + "' no reconocido. Valores válidos: "
                    + Arrays.toString(EstadoPaciente.values()));
        }
    }
}
