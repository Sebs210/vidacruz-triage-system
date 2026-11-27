package com.vidacruz.triage;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

/** Reloj controlable: {@link #avanzar(Duration)} simula el paso del tiempo para vencer SLAs al instante. */
public class RelojDePrueba extends Clock {

    private final AtomicReference<Instant> ahora = new AtomicReference<>(Instant.now());

    public void avanzar(Duration d) {
        ahora.updateAndGet(t -> t.plus(d));
    }

    public void fijar(Instant t) {
        ahora.set(t);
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
