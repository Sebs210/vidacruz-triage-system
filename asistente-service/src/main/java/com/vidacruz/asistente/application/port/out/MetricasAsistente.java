package com.vidacruz.asistente.application.port.out;

public interface MetricasAsistente {

    enum Resultado { CON_PROTOCOLO, SIN_PROTOCOLO, FUENTES_INVALIDAS, DEGRADADO }

    void consulta(Resultado resultado);

    void fragmentosRecuperados(int cantidad);

    void eventoVista(String tipo);

    MetricasAsistente NOOP = new MetricasAsistente() {
        @Override public void consulta(Resultado resultado) { }
        @Override public void fragmentosRecuperados(int cantidad) { }
        @Override public void eventoVista(String tipo) { }
    };
}
