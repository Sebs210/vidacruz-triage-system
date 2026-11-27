package com.vidacruz.asistente.infrastructure.web;

import com.vidacruz.asistente.domain.exception.LlmNoDisponibleException;
import com.vidacruz.asistente.domain.exception.PreguntaInvalidaException;
import com.vidacruz.asistente.infrastructure.observabilidad.CorrelacionWebFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.codec.DecodingException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.ServerWebInputException;

import java.util.List;

/** Respuestas de error RFC 9457 con correlationId. El modo degradado del LLM se expone como 503 explícito. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class ManejadorErrores {

    private static final Logger log = LoggerFactory.getLogger(ManejadorErrores.class);

    record ErrorCampo(String campo, String mensaje) {
    }

    @ExceptionHandler(WebExchangeBindException.class)
    ProblemDetail validacion(WebExchangeBindException ex, ServerWebExchange exchange) {
        List<ErrorCampo> errores = ex.getFieldErrors().stream().map(f -> new ErrorCampo(f.getField(), f.getDefaultMessage())).toList();
        ProblemDetail pd = problema(HttpStatus.BAD_REQUEST, "Solicitud inválida", "Campos inválidos", exchange);
        pd.setProperty("errores", errores);
        return pd;
    }

    @ExceptionHandler({ServerWebInputException.class, DecodingException.class})
    ProblemDetail entradaInvalida(Exception ex, ServerWebExchange exchange) {
        return problema(HttpStatus.BAD_REQUEST, "Solicitud inválida",
                "El cuerpo de la solicitud no es un JSON válido o contiene tipos incorrectos", exchange);
    }

    @ExceptionHandler(PreguntaInvalidaException.class)
    ProblemDetail preguntaInvalida(PreguntaInvalidaException ex, ServerWebExchange exchange) {
        return problema(HttpStatus.BAD_REQUEST, "Pregunta inválida", ex.getMessage(), exchange);
    }

    /** Modo degradado: el proveedor de IA no está disponible. El resto del sistema sigue operando. */
    @ExceptionHandler(LlmNoDisponibleException.class)
    ProblemDetail llmNoDisponible(LlmNoDisponibleException ex, ServerWebExchange exchange) {
        ProblemDetail pd = problema(HttpStatus.SERVICE_UNAVAILABLE, "Asistente clínico no disponible",
                "El asistente clínico está en modo degradado porque el proveedor de IA no responde. "
                        + "Consulte los protocolos impresos y reintente en unos minutos. Motivo: " + ex.getMessage(), exchange);
        pd.setProperty("modoDegradado", true);
        pd.setProperty("circuitoAbierto", ex.circuitoAbierto());
        exchange.getResponse().getHeaders().set("Retry-After", ex.circuitoAbierto() ? "30" : "10");
        return pd;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail estadoHttp(ResponseStatusException ex, ServerWebExchange exchange) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        HttpStatus efectivo = status == null ? HttpStatus.INTERNAL_SERVER_ERROR : status;
        return problema(efectivo, efectivo.getReasonPhrase(), ex.getReason() != null ? ex.getReason() : efectivo.getReasonPhrase(), exchange);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail inesperado(Exception ex, ServerWebExchange exchange) {
        log.error("Error no controlado en {} {}", exchange.getRequest().getMethod(), exchange.getRequest().getPath(), ex);
        return problema(HttpStatus.INTERNAL_SERVER_ERROR, "Error interno",
                "Ocurrió un error inesperado. Use el correlationId para rastrearlo en los logs.", exchange);
    }

    static ProblemDetail problema(HttpStatus status, String titulo, String detalle, ServerWebExchange exchange) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detalle);
        pd.setTitle(titulo);
        pd.setInstance(exchange.getRequest().getURI());
        String correlationId = exchange.getAttribute(CorrelacionWebFilter.ATTR_CORRELATION_ID);
        if (correlationId != null) {
            pd.setProperty("correlationId", correlationId);
        }
        return pd;
    }
}
