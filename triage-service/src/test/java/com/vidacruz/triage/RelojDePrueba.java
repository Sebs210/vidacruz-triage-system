package com.vidacruz.triage;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Reloj controlable: {@link #avanzar(Duration)} simula el paso del tiempo para vencer SLAs al instante.
 * Precisión de milisegundos: PostgreSQL redondea a microsegundos y un instante con nanos podría quedar
 * por encima del original al leerlo, alterando cálculos de duración en el límite exacto.
 */
public class RelojDePrueba extends Clock {

    private final AtomicReference<Instant> ahora = new AtomicReference<>(Instant.now().truncatedTo(ChronoUnit.MILLIS));

    public void avanzar(Duration d) {
        ahora.updateAndGet(t -> t.plus(d));
    }

    public void fijar(Instant t) {
        ahora.set(t.truncatedTo(ChronoUnit.MILLIS));
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return ahora.get();
    }

    @TestConfiguration
    public static class Config {
        @Bean
        @Primary
        public RelojDePrueba relojDePrueba() {
            return new RelojDePrueba();
        }
    }
}
