package com.vidacruz.triage.infrastructure.seguridad;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidacruz.triage.infrastructure.observabilidad.CorrelacionWebFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.AuthenticationWebFilter;
import org.springframework.security.web.server.authentication.ServerAuthenticationConverter;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Autenticación por API key en el header {@code X-API-Key} (ver README › Seguridad).
 * Sin sesión ni CSRF (API stateless). Los probes de health y las métricas quedan abiertos para la plataforma.
 */
@Configuration
@EnableWebFluxSecurity
class SeguridadConfig {

    static final String HEADER_API_KEY = "X-API-Key";

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http, SeguridadProperties properties, ObjectMapper objectMapper) {
        ReactiveAuthenticationManager manager = new ApiKeyAuthenticationManager(properties.clavesPorCliente());
        AuthenticationWebFilter apiKeyFilter = new AuthenticationWebFilter(manager);
        apiKeyFilter.setServerAuthenticationConverter(convertidorApiKey());
        apiKeyFilter.setSecurityContextRepository(NoOpServerSecurityContextRepository.getInstance());
        apiKeyFilter.setAuthenticationFailureHandler((webFilterExchange, ex) ->
                responder(webFilterExchange.getExchange(), objectMapper, "API key inválida"));

        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(ex -> ex
                        .pathMatchers("/actuator/health", "/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                        .anyExchange().hasAuthority(ApiKeyAuthenticationManager.ROL))
                .addFilterAt(apiKeyFilter, SecurityWebFiltersOrder.AUTHENTICATION)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((exchange, ex) -> responder(exchange, objectMapper,
                                "Falta el header " + HEADER_API_KEY))
                        .accessDeniedHandler((exchange, ex) -> responder(exchange, objectMapper, "Acceso denegado")))
                .build();
    }

    private static ServerAuthenticationConverter convertidorApiKey() {
        return exchange -> {
            String key = exchange.getRequest().getHeaders().getFirst(HEADER_API_KEY);
            if (key == null || key.isBlank()) {
                return Mono.empty();
            }
            return Mono.just(UsernamePasswordAuthenticationToken.unauthenticated("api-key", key.trim()));
        };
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
        return Mono.fromCallable(() -> objectMapper.writeValueAsBytes(pd))
                .flatMap(bytes -> {
                    DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(bytes);
                    return exchange.getResponse().writeWith(Mono.just(buffer));
                });
    }
}
