package com.vidacruz.asistente.application.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Parámetros del RAG.
 *
 * @param maximoFragmentos  cuántos fragmentos se pasan al modelo como contexto
 * @param similitudMinima   similitud coseno mínima (0..1) para considerar un fragmento relevante; por debajo, "sin protocolo"
 * @param longitudMinima    longitud mínima de la pregunta
 * @param longitudMaxima    longitud máxima de la pregunta
 */
@ConfigurationProperties(prefix = "asistente.rag")
public record RagProperties(
        @DefaultValue("4") int maximoFragmentos,
        @DefaultValue("0.50") double similitudMinima,
        @DefaultValue("5") int longitudMinima,
        @DefaultValue("500") int longitudMaxima) {
}
