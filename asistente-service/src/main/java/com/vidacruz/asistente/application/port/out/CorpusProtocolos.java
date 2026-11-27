package com.vidacruz.asistente.application.port.out;

import com.vidacruz.asistente.domain.model.Fragmento;

import java.util.List;

/** Origen del corpus oficial (archivo versionado en el repositorio). */
public interface CorpusProtocolos {

    List<Fragmento> fragmentos();

    /** Huella del contenido: si cambia, se reindexa. */
    String checksum();
}
