package com.vidacruz.triage.infrastructure.seguridad;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

/** Valida la API key con comparación en tiempo constante. */
class ApiKeyAuthenticationManager implements ReactiveAuthenticationManager {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyAuthenticationManager.class);
    static final String ROL = "ROLE_API_CLIENT";

    private final Map<String, String> clavesPorCliente;

    ApiKeyAuthenticationManager(Map<String, String> clavesPorCliente) {
        this.clavesPorCliente = clavesPorCliente;
        if (clavesPorCliente.isEmpty()) {
            log.error("No hay API keys configuradas (TRIAGE_API_KEYS): todas las peticiones a la API serán rechazadas con 401");
        }
    }

    @Override
    public Mono<Authentication> authenticate(Authentication authentication) {
        String presentada = String.valueOf(authentication.getCredentials());
        return Mono.fromSupplier(() -> {
            for (Map.Entry<String, String> entrada : clavesPorCliente.entrySet()) {
                if (MessageDigest.isEqual(entrada.getKey().getBytes(StandardCharsets.UTF_8), presentada.getBytes(StandardCharsets.UTF_8))) {
                    return UsernamePasswordAuthenticationToken.authenticated(entrada.getValue(), null,
                            List.of(new SimpleGrantedAuthority(ROL)));
                }
            }
            throw new BadCredentialsException("API key inválida");
        });
    }
}
