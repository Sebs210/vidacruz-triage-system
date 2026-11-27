package com.vidacruz.triage.application.service;

import com.vidacruz.triage.application.port.in.ReporteOperacionUseCase;
import com.vidacruz.triage.application.port.out.ReporteOperacionRepository;
import com.vidacruz.triage.domain.exception.RangoReporteInvalidoException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.time.Instant;

/** RF-05. Valida el rango y delega el cálculo a SQL. */
@Service
public class ReporteOperacionService implements ReporteOperacionUseCase {

    static final Duration RANGO_MAXIMO = Duration.ofDays(31);

    private final ReporteOperacionRepository repository;

    public ReporteOperacionService(ReporteOperacionRepository repository) {
        this.repository = repository;
    }

    @Override
    public Flux<FilaReporteOperacion> generar(Instant desde, Instant hasta) {
        if (!desde.isBefore(hasta)) {
            return Flux.error(new RangoReporteInvalidoException("'desde' debe ser anterior a 'hasta'"));
        }
        if (Duration.between(desde, hasta).compareTo(RANGO_MAXIMO) > 0) {
            return Flux.error(new RangoReporteInvalidoException("El rango máximo del reporte es de 31 días"));
        }
        return repository.reportePorHora(desde, hasta);
    }
}
