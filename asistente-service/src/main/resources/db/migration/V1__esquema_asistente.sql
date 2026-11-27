-- Vector store del corpus de protocolos (ADR-004: pgvector accedido por R2DBC)
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE fragmento_protocolo (
    id         UUID PRIMARY KEY,
    protocolo  VARCHAR(40)  NOT NULL,
    titulo     VARCHAR(200) NOT NULL,
    seccion    VARCHAR(120) NOT NULL,
    contenido  TEXT         NOT NULL,
    embedding  vector(1536) NOT NULL,
    indexado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (protocolo, seccion)
);

-- Índice HNSW para búsqueda por similitud coseno (innecesario con decenas de filas, imprescindible con miles)
CREATE INDEX idx_fragmento_embedding ON fragmento_protocolo USING hnsw (embedding vector_cosine_ops);

-- Versión del corpus indexado: evita reembeber en cada arranque
CREATE TABLE corpus_version (
    id          SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    checksum    VARCHAR(64) NOT NULL,
    indexado_en TIMESTAMPTZ NOT NULL DEFAULT now()
);
