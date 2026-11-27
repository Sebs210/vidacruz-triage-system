# syntax=docker/dockerfile:1.7
# ---------- build ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
COPY triage-service/pom.xml triage-service/pom.xml
COPY asistente-service/pom.xml asistente-service/pom.xml
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -pl asistente-service -am dependency:go-offline -DskipTests || true
COPY asistente-service/src asistente-service/src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -pl asistente-service -am package -DskipTests \
    && java -Djarmode=tools -jar asistente-service/target/asistente-service-*.jar extract --layers --launcher --destination /layers

# ---------- runtime ----------
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app && apk add --no-cache curl
WORKDIR /app
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
USER app
EXPOSE 8082
ENV SPRING_PROFILES_ACTIVE=json \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseG1GC -Djava.security.egd=file:/dev/./urandom"
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=5 \
    CMD curl -fs http://localhost:8082/actuator/health/liveness || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
