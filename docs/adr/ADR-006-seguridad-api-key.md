# ADR-006 — Autenticación por API key y manejo de secretos

**Estado:** aceptada · **Fecha:** 2026-11-27

## Contexto

Se exige autenticación básica (JWT o API key) en los endpoints, ninguna credencial hardcodeada y validación de
entradas. Los clientes de estas APIs son sistemas (recepción, estaciones médicas, tableros), no usuarios finales
con sesión interactiva.

## Decisión

- **API key por header `X-API-Key`**, validada con Spring Security WebFlux (`AuthenticationWebFilter` +
  `ReactiveAuthenticationManager`), comparación en tiempo constante (`MessageDigest.isEqual`), sin sesión ni CSRF.
- Las claves se configuran como `nombre:clave[,nombre2:clave2]` (`TRIAGE_API_KEYS`, `ASISTENTE_API_KEYS`). El
  nombre identifica al cliente en logs; la clave nunca se registra. **No hay valor por defecto**: sin claves
  configuradas, todo responde 401 y se registra un error al arrancar.
- Abiertos sin autenticación solo `/actuator/health/**`, `/actuator/info` y `/actuator/prometheus` (probes y
  scraping de la plataforma). En producción, Prometheus debería scrapear por red interna o puerto de gestión separado.
- Errores de autenticación en formato RFC 9457 con `correlationId`.
- **Secretos**: `.env` local ignorado por git (con `.env.example` documentado); en Azure, *secrets* de Container
  Apps generados por el script de despliegue; en AKS, `Secret` de Kubernetes (recomendado Key Vault CSI).
  La API key de Azure OpenAI se lee con `az` en el momento del despliegue y nunca se escribe en disco.
- **Validación de entradas** con Bean Validation en los DTOs (rangos de RF-01, regla cruzada diastólica < sistólica,
  longitud de la pregunta) y `CHECK` constraints equivalentes en la base de datos como segunda línea.

## Alternativas consideradas

- *JWT (Entra ID / OAuth2 resource server)*: la opción correcta cuando haya identidades de usuario (médico que
  hace el acuse de una alerta). Hoy no hay IdP definido; la API key es suficiente para sistemas y se puede
  sustituir cambiando solo `SeguridadConfig`. El campo `atendidaPor` del acuse quedaría entonces derivado del token.
- *mTLS*: fuerte, pero operativamente pesado para una prueba y sin PKI corporativa conocida.

## Consecuencias

- Integración trivial para clientes de sistema; rotación = cambiar el secret y reiniciar (+).
- Sin roles ni identidad de usuario: todas las claves tienen los mismos permisos (±). Evolución natural: JWT con
  roles `RECEPCION`, `MEDICO`, `ADMIN`.
