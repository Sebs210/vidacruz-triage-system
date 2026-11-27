package com.vidacruz.asistente.infrastructure.seguridad;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/** API keys aceptadas en formato {@code nombre:clave,nombre2:clave2} (variable {@code ASISTENTE_API_KEYS}). */
@ConfigurationProperties(prefix = "asistente.seguridad")
public class SeguridadProperties {

    private String apiKeys = "";

    public String getApiKeys() {
        return apiKeys;
    }

    public void setApiKeys(String apiKeys) {
        this.apiKeys = apiKeys == null ? "" : apiKeys;
    }

    public Map<String, String> clavesPorCliente() {
        Map<String, String> resultado = new LinkedHashMap<>();
        for (String par : apiKeys.split(",")) {
            String p = par.trim();
            if (p.isEmpty()) {
                continue;
            }
            int sep = p.indexOf(':');
            if (sep <= 0 || sep == p.length() - 1) {
                throw new IllegalStateException("ASISTENTE_API_KEYS debe tener el formato nombre:clave[,nombre2:clave2]");
            }
            resultado.put(p.substring(sep + 1).trim(), p.substring(0, sep).trim());
        }
        return resultado;
    }
}
