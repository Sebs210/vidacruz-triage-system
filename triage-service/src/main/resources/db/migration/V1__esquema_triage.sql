-- =====================================================================
-- Esquema del servicio de triaje
-- =====================================================================

CREATE TABLE paciente (
    id                     UUID PRIMARY KEY,
    nombre_completo        VARCHAR(100) NOT NULL,
    edad                   SMALLINT     NOT NULL CHECK (edad BETWEEN 0 AND 120),
    frecuencia_cardiaca    SMALLINT     NOT NULL CHECK (frecuencia_cardiaca BETWEEN 20 AND 250),
    presion_sistolica      SMALLINT     NOT NULL CHECK (presion_sistolica BETWEEN 60 AND 260),
    presion_diastolica     SMALLINT     NOT NULL CHECK (presion_diastolica BETWEEN 30 AND 160 AND presion_diastolica < presion_sistolica),
    spo2                   SMALLINT     NOT NULL CHECK (spo2 BETWEEN 70 AND 100),
    temperatura            NUMERIC(4, 1) NOT NULL CHECK (temperatura BETWEEN 34.0 AND 42.0),
    dolor                  SMALLINT     NOT NULL CHECK (dolor BETWEEN 0 AND 10),
    gcs                    SMALLINT     NOT NULL CHECK (gcs BETWEEN 3 AND 15),
    queja_principal        TEXT         NOT NULL,
    nivel                  VARCHAR(20)  NOT NULL CHECK (nivel IN ('CRITICO', 'URGENTE', 'URGENTE_2', 'NO_URGENTE', 'NO_URGENTE_2')),
    sla_minutos            INTEGER      NOT NULL CHECK (sla_minutos > 0),
    estado                 VARCHAR(20)  NOT NULL CHECK (estado IN ('REGISTRADO', 'EN_CONSULTA', 'ALTA')),
    escalado               BOOLEAN      NOT NULL DEFAULT FALSE,
    fecha_registro         TIMESTAMPTZ  NOT NULL,
    fecha_estado_actual    TIMESTAMPTZ  NOT NULL,
    fecha_primera_consulta TIMESTAMPTZ,
    fecha_escalado         TIMESTAMPTZ
);

-- Índice parcial para el monitor de SLA: solo los pacientes que aún pueden escalarse (RN-03)
CREATE INDEX idx_paciente_pendientes_sla
    ON paciente (fecha_registro)
    WHERE estado = 'REGISTRADO' AND escalado = FALSE;

-- Reporte de operación por rango de fechas (RF-05)
CREATE INDEX idx_paciente_fecha_registro ON paciente (fecha_registro);

-- =====================================================================
-- Auditoría clínica (RN-04): append-only
-- =====================================================================

CREATE TABLE auditoria_clinica (
    id              UUID PRIMARY KEY,
    paciente_id     UUID        NOT NULL REFERENCES paciente (id),
    timestamp       TIMESTAMPTZ NOT NULL,
    estado_anterior VARCHAR(20),
    estado_nuevo    VARCHAR(20) NOT NULL,
    tipo_evento     VARCHAR(40) NOT NULL,
    detalle         TEXT
);

CREATE INDEX idx_auditoria_paciente ON auditoria_clinica (paciente_id, timestamp);
CREATE INDEX idx_auditoria_timestamp_tipo ON auditoria_clinica (timestamp, tipo_evento);

-- La auditoría es inmutable a nivel de base de datos: ningún UPDATE/DELETE prospera,
-- ni siquiera desde la propia aplicación. La API tampoco expone un endpoint de borrado.
CREATE OR REPLACE FUNCTION auditoria_inmutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'La auditoría clínica es inmutable (operación % no permitida)', TG_OP
        USING ERRCODE = 'insufficient_privilege';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_auditoria_inmutable
    BEFORE UPDATE OR DELETE ON auditoria_clinica
    FOR EACH ROW EXECUTE FUNCTION auditoria_inmutable();

-- =====================================================================
-- Outbox transaccional de eventos de integración (ADR-003)
-- =====================================================================

CREATE TABLE evento_outbox (
    id           UUID PRIMARY KEY,
    tipo         VARCHAR(40) NOT NULL,
    clave        VARCHAR(64) NOT NULL,
    payload      TEXT        NOT NULL,
    creado_en    TIMESTAMPTZ NOT NULL,
    publicado_en TIMESTAMPTZ,
    intentos     INTEGER     NOT NULL DEFAULT 0,
    ultimo_error TEXT
);

CREATE INDEX idx_outbox_pendientes ON evento_outbox (creado_en) WHERE publicado_en IS NULL;

-- =====================================================================
-- Alertas de escalamiento al equipo médico (RF-06)
-- =====================================================================

CREATE TABLE alerta_escalamiento (
    id                UUID PRIMARY KEY,
    paciente_id       UUID         NOT NULL REFERENCES paciente (id),
    nombre_paciente   VARCHAR(100) NOT NULL,
    nivel             VARCHAR(20)  NOT NULL,
    sla_minutos       INTEGER      NOT NULL,
    minutos_esperando BIGINT       NOT NULL,
    creada_en         TIMESTAMPTZ  NOT NULL,
    estado_entrega    VARCHAR(20)  NOT NULL CHECK (estado_entrega IN ('PENDIENTE', 'ENTREGADA', 'FALLIDA')),
    entregada_en      TIMESTAMPTZ,
    atendida_en       TIMESTAMPTZ,
    atendida_por      VARCHAR(100)
);

CREATE INDEX idx_alerta_pendientes ON alerta_escalamiento (creada_en) WHERE atendida_en IS NULL;
