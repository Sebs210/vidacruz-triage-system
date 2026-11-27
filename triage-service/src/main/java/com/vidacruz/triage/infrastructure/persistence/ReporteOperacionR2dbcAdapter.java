package com.vidacruz.triage.infrastructure.persistence;

import com.vidacruz.triage.application.port.in.ReporteOperacionUseCase.FilaReporteOperacion;
import com.vidacruz.triage.application.port.out.ReporteOperacionRepository;
import com.vidacruz.triage.domain.model.NivelTriaje;
import io.r2dbc.spi.Row;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * RF-05. Todo el cálculo ocurre en PostgreSQL:
 * <ul>
 *   <li>Subconsulta correlacionada sobre la auditoría para obtener la primera entrada a consulta de cada paciente.</li>
 *   <li>Agregados con filtro ({@code COUNT(*) FILTER (WHERE ...)}) para el conteo por nivel y escalados.</li>
 *   <li>{@code PERCENTILE_CONT(0.95) WITHIN GROUP} para el p95 de espera y {@code AVG} para el promedio.</li>
 *   <li>Window functions: {@code RANK() OVER (ORDER BY COUNT(*) DESC)} para la posición de cada hora por volumen
 *       y {@code ROW_NUMBER() OVER (PARTITION BY hora ...)} para verificar el p95 por rango más cercano.</li>
 * </ul>
 * La aplicación solo mapea filas; nunca itera sobre los pacientes para agregar.
 */
@Repository
class ReporteOperacionR2dbcAdapter implements ReporteOperacionRepository {

    private static final String SQL = """
            WITH pacientes_rango AS (
                SELECT p.id,
                       date_trunc('hour', p.fecha_registro AT TIME ZONE 'UTC') AS hora,
                       p.nivel,
                       p.escalado,
                       p.fecha_registro,
                       (SELECT MIN(a."timestamp")
                          FROM auditoria_clinica a
                         WHERE a.paciente_id = p.id
                           AND a.tipo_evento = 'PACIENTE_EN_CONSULTA') AS primera_consulta
                  FROM paciente p
                 WHERE p.fecha_registro >= :desde
                   AND p.fecha_registro <  :hasta
            ),
            esperas AS (
                SELECT hora,
                       nivel,
                       escalado,
                       EXTRACT(EPOCH FROM (primera_consulta - fecha_registro)) / 60.0 AS espera_min,
                       ROW_NUMBER() OVER (PARTITION BY hora ORDER BY (primera_consulta - fecha_registro)) AS pos_espera,
                       COUNT(primera_consulta) OVER (PARTITION BY hora) AS atendidos_hora
                  FROM pacientes_rango
            ),
            por_hora AS (
                SELECT hora,
                       COUNT(*)                                                     AS total_registrados,
                       COUNT(*) FILTER (WHERE nivel = 'CRITICO')                    AS critico,
                       COUNT(*) FILTER (WHERE nivel = 'URGENTE')                    AS urgente,
                       COUNT(*) FILTER (WHERE nivel = 'URGENTE_2')                  AS urgente_2,
                       COUNT(*) FILTER (WHERE nivel = 'NO_URGENTE')                 AS no_urgente,
                       COUNT(*) FILTER (WHERE nivel = 'NO_URGENTE_2')               AS no_urgente_2,
                       COUNT(espera_min)                                            AS pacientes_atendidos,
                       AVG(espera_min)                                              AS espera_promedio_min,
                       PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY espera_min)     AS espera_p95_min,
                       MAX(espera_min) FILTER (WHERE pos_espera <= CEIL(0.95 * atendidos_hora)) AS espera_p95_rango_min,
                       MAX(espera_min)                                              AS espera_maxima_min,
                       COUNT(*) FILTER (WHERE escalado)                             AS escalados
                  FROM esperas
                 GROUP BY hora
            )
            SELECT por_hora.*,
                   RANK() OVER (ORDER BY total_registrados DESC, hora) AS ranking_volumen
              FROM por_hora
             ORDER BY hora
            """;

    private final DatabaseClient client;

    ReporteOperacionR2dbcAdapter(DatabaseClient client) {
        this.client = client;
    }

    @Override
    public Flux<FilaReporteOperacion> reportePorHora(Instant desde, Instant hasta) {
        return client.sql(SQL)
                .bind("desde", desde)
                .bind("hasta", hasta)
                .map((row, meta) -> mapear(row))
                .all();
    }

    private static FilaReporteOperacion mapear(Row row) {
        Map<String, Long> porNivel = new LinkedHashMap<>();
        porNivel.put(NivelTriaje.CRITICO.name(), entero(row, "critico"));
        porNivel.put(NivelTriaje.URGENTE.name(), entero(row, "urgente"));
        porNivel.put(NivelTriaje.URGENTE_2.name(), entero(row, "urgente_2"));
        porNivel.put(NivelTriaje.NO_URGENTE.name(), entero(row, "no_urgente"));
        porNivel.put(NivelTriaje.NO_URGENTE_2.name(), entero(row, "no_urgente_2"));

        LocalDateTime hora = row.get("hora", LocalDateTime.class);
        return new FilaReporteOperacion(
                hora.toInstant(ZoneOffset.UTC),
                entero(row, "total_registrados"),
                porNivel,
                entero(row, "pacientes_atendidos"),
                decimal(row, "espera_promedio_min"),
                decimal(row, "espera_p95_min"),
                decimal(row, "espera_maxima_min"),
                entero(row, "escalados"),
                entero(row, "ranking_volumen"));
    }

    private static long entero(Row row, String columna) {
        Long v = row.get(columna, Long.class);
        return v == null ? 0 : v;
    }

    private static Double decimal(Row row, String columna) {
        BigDecimal v = row.get(columna, BigDecimal.class);
        return v == null ? null : v.setScale(2, java.math.RoundingMode.HALF_UP).doubleValue();
    }
}
