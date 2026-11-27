package com.vidacruz.asistente.domain.model;

/** Fragmento recuperado junto con su similitud coseno con la pregunta (0..1). */
public record FragmentoRelevante(Fragmento fragmento, double similitud) {
}
