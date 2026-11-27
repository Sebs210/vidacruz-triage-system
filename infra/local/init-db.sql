-- Una base de datos y un usuario por microservicio (aislamiento de datos; cada servicio es dueño de su esquema).
CREATE USER triage WITH PASSWORD 'triage';
CREATE DATABASE triage OWNER triage;

CREATE USER asistente WITH PASSWORD 'asistente';
CREATE DATABASE asistente OWNER asistente;

-- pgvector debe crearse por un superusuario; Flyway del asistente ejecuta CREATE EXTENSION IF NOT EXISTS (idempotente).
\connect asistente
CREATE EXTENSION IF NOT EXISTS vector;
