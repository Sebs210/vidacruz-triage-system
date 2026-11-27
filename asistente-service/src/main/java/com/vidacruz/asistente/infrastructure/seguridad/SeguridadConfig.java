package com.vidacruz.asistente.infrastructure.seguridad;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidacruz.asistente.infrastructure.observabilidad.CorrelacionWebFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.AuthenticationWebFilter;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

/** Autenticación por API key ({@code X-API-Key}), stateless. Health y métricas abiertos para la plataforma. */
@Configuration
@EnableWebFluxSecurity
class SeguridadConfig {

    private static final Logger log = LoggerFactory.getLogger(SeguridadConfig.class);
    static final String HEADER_API_KEY = "X-API-Key";
    static final String ROL = "ROLE_API_CLIENT";

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http, SeguridadProperties properties, ObjectMapper objectMapper) {
        Map<String, String> claves = properties.clavesPorCliente();
        if (claves.isEmpty()) {
            log.error("No hay API keys configuradas (ASISTENTE_API_KEYS): todas las peticiones a la API serán rechazadas con 401");
        }
        ReactiveAuthenticationManager manager = auth -> Mono.fromSupplier(() -> {
            byte[] presentada = String.valueOf(auth.getCredentials()).getBytes(StandardCharsets.UTF_8);
            for (Map.Entry<String, String> e : claves.entrySet()) {
                if (MessageDigest.isEqual(e.getKey().getBytes(StandardCharsets.UTF_8), presentada)) {
                    return UsernamePasswordAuthenticationToken.authenticated(e.getValue(), null, List.of(new SimpleGrantedAuthority(ROL)));
                }
            }
            throw new BadCredentialsException("API key inválida");
        });

        AuthenticationWebFilter filtro = new AuthenticationWebFilter(manager);
        filtro.setServerAuthenticationConverter(exchange -> {
            String key = exchange.getRequest().getHeaders().getFirst(HEADER_API_KEY);
            return (key == null || key.isBlank()) ? Mono.empty()
                    : Mono.just(UsernamePasswordAuthenticationToken.unauthenticated("api-key", key.trim()));
        });
        filtro.setSecurityContextRepository(NoOpServerSecurityContextRepository.getInstance());
        filtro.setAuthenticationFailureHandler((wfe, ex) -> responder(wfe.getExchange(), objectMapper, "API key inválida"));

        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(ex -> ex
                        .pathMatchers("/actuator/health", "/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                        .anyExchange().hasAuthority(ROL))
                .addFilterAt(filtro, SecurityWebFiltersOrder.AUTHENTICATION)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((exchange, ex) -> responder(exchange, objectMapper, "Falta el header " + HEADER_API_KEY))
                        .accessDeniedHandler((exchange, ex) -> responder(exchange, objectMapper, "Acceso denegado")))
                .build();
    }

    private static Mono<Void> responder(ServerWebExchange exchange, ObjectMapper objectMapper, String detalle) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, detalle);
        pd.setTitle("No autenticado");
        pd.setInstance(exchange.getRequest().getURI());
        String correlationId = exchange.getAttribute(CorrelacionWebFilter.ATTR_CORRELATION_ID);
        if (correlationId != null) {
            pd.setProperty("correlationId", correlationId);
        }
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        return Mono.fromCallable(() -> objectMapper.writeValueAsBytes(pd)).flatMap(bytes -> {
            DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(bytes);
            return exchange.getResponse().writeWith(Mono.just(buffer));
        });
    }
}
