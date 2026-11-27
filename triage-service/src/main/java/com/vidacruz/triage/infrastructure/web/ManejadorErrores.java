package com.vidacruz.triage.infrastructure.web;

import com.vidacruz.triage.domain.exception.AlertaNoEncontradaException;
import com.vidacruz.triage.domain.exception.PacienteNoEncontradoException;
import com.vidacruz.triage.domain.exception.RangoReporteInvalidoException;
import com.vidacruz.triage.domain.exception.TransicionInvalidaException;
import com.vidacruz.triage.infrastructure.observabilidad.CorrelacionWebFilter;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.codec.DecodingException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.MissingRequestValueException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.ServerWebInputException;

import java.util.List;

/**
 * Respuestas de error uniformes (RFC 9457 Problem Details) con el correlationId de la petición.
 * Nunca se filtran stack traces ni detalles internos al cliente.
 */
@RestControllerAdvice
@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
class ManejadorErrores {

    private static final Logger log = LoggerFactory.getLogger(ManejadorErrores.class);

    record ErrorCampo(String campo, String mensaje, Object valorRechazado) {
    }

    /** RF-01: valor fuera de rango → 400 indicando el campo inválido. */
    @ExceptionHandler(WebExchangeBindException.class)
    ProblemDetail validacion(WebExchangeBindException ex, ServerWebExchange exchange) {
        List<ErrorCampo> errores = ex.getFieldErrors().stream()
                .map(ManejadorErrores::aErrorCampo)
                .toList();
        String resumen = errores.isEmpty() ? "Solicitud inválida"
                : "Campos inválidos: " + String.join(", ", errores.stream().map(ErrorCampo::campo).distinct().toList());
        ProblemDetail pd = problema(HttpStatus.BAD_REQUEST, "Solicitud inválida", resumen, exchange);
        pd.setProperty("errores", errores);
        return pd;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ProblemDetail restricciones(ConstraintViolationException ex, ServerWebExchange exchange) {
        List<ErrorCampo> errores = ex.getConstraintViolations().stream()
                .map(v -> new ErrorCampo(v.getPropertyPath().toString(), v.getMessage(), v.getInvalidValue()))
                .toList();
        ProblemDetail pd = problema(HttpStatus.BAD_REQUEST, "Solicitud inválida", "Campos inválidos", exchange);
        pd.setProperty("errores", errores);
        return pd;
    }

    @ExceptionHandler({ServerWebInputException.class, DecodingException.class, MissingRequestValueException.class})
    ProblemDetail entradaInvalida(Exception ex, ServerWebExchange exchange) {
        String detalle;
        if (ex instanceof MissingRequestValueException mrve) {
            detalle = "Falta el parámetro obligatorio '" + mrve.getName() + "'";
        } else if (ex instanceof DecodingException || (ex instanceof ServerWebInputException swie && swie.getCause() instanceof DecodingException)) {
            detalle = "El cuerpo de la solicitud no es un JSON válido o contiene tipos incorrectos";
        } else if (ex instanceof ServerWebInputException swie && swie.getReason() != null && swie.getReason().contains("no reconocido")) {
            detalle = swie.getReason();
        } else if (ex instanceof ServerWebInputException swie && swie.getCause() instanceof org.springframework.beans.TypeMismatchException) {
            detalle = "Formato inválido en un parámetro: se esperan fechas ISO 8601 (p. ej. 2026-11-27T10:00:00Z) y UUID válidos";
        } else {
            detalle = "El cuerpo o los parámetros de la solicitud no son válidos";
        }
        return problema(HttpStatus.BAD_REQUEST, "Solicitud inválida", detalle, exchange);
    }

    @ExceptionHandler(RangoReporteInvalidoException.class)
    ProblemDetail rangoInvalido(RangoReporteInvalidoException ex, ServerWebExchange exchange) {
        return problema(HttpStatus.BAD_REQUEST, "Rango de fechas inválido", ex.getMessage(), exchange);
    }

    @ExceptionHandler({PacienteNoEncontradoException.class, AlertaNoEncontradaException.class})
    ProblemDetail noEncontrado(RuntimeException ex, ServerWebExchange exchange) {
        return problema(HttpStatus.NOT_FOUND, "Recurso no encontrado", ex.getMessage(), exchange);
    }

    /** RF-02: transición inválida → 409 con mensaje descriptivo. */
    @ExceptionHandler(TransicionInvalidaException.class)
    ProblemDetail transicionInvalida(TransicionInvalidaException ex, ServerWebExchange exchange) {
        ProblemDetail pd = problema(HttpStatus.CONFLICT, "Transición de estado inválida", ex.getMessage(), exchange);
        pd.setProperty("estadoActual", ex.estadoActual().name());
        pd.setProperty("estadoSolicitado", ex.estadoSolicitado().name());
        pd.setProperty("transicionesPermitidas", ex.estadoActual().transicionesPermitidas().stream().map(Enum::name).toList());
        return pd;
    }

    /** Errores HTTP del propio framework (405, 406, 415, 404 de ruta...): se respeta su código. */
    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail estadoHttp(ResponseStatusException ex, ServerWebExchange exchange) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        String titulo = status == null ? "Error" : status.getReasonPhrase();
        String detalle = ex.getReason() != null ? ex.getReason() : titulo;
        return problema(status == null ? HttpStatus.INTERNAL_SERVER_ERROR : status, titulo, detalle, exchange);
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

    private static ErrorCampo aErrorCampo(FieldError fe) {
        String campo = fe.getField();
        // La regla cruzada se expone con el nombre del campo clínico afectado
        if ("presionDiastolicaMenorQueSistolica".equals(campo)) {
            campo = "presionDiastolica";
        }
        Object valor = fe.getRejectedValue() instanceof Boolean ? null : fe.getRejectedValue();
        return new ErrorCampo(campo, fe.getDefaultMessage(), valor);
    }
}
