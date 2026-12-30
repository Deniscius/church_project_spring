# syntax=docker/dockerfile:1.7
# Missanye API — context: Backend/
# Bonnes pratiques : BuildKit cache, layered JAR (Spring Boot tools), non-root, polices PDF

# ---------------------------------------------------------------------------
# 1) Build Maven (cache ~/.m2 entre les builds)
# ---------------------------------------------------------------------------
FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /workspace

COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -DskipTests dependency:go-offline

COPY src ./src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -DskipTests package \
    && mv target/church_project_spring-*.jar /workspace/application.jar

# ---------------------------------------------------------------------------
# 2) Extraction des couches (jarmode=tools, Spring Boot 3.5+)
# ---------------------------------------------------------------------------
FROM eclipse-temurin:25-jre-jammy AS extract
WORKDIR /extract
COPY --from=build /workspace/application.jar application.jar
RUN java -Djarmode=tools -jar application.jar extract \
    --layers \
    --destination extracted \
    --application-filename application.jar

# ---------------------------------------------------------------------------
# 3) Runtime minimal
# ---------------------------------------------------------------------------
FROM eclipse-temurin:25-jre-jammy AS runtime

# OpenPDF (reçus) : fontconfig + DejaVu ; curl pour HEALTHCHECK
RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        fontconfig \
        fonts-dejavu-core \
        curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 spring \
    && useradd --system --uid 10001 --gid spring \
        --home-dir /app --shell /usr/sbin/nologin spring \
    && mkdir -p /app/uploads \
    && chown -R spring:spring /app

WORKDIR /app

# Couches stables d'abord → meilleur cache image
COPY --from=extract --chown=spring:spring /extract/extracted/dependencies/ ./
COPY --from=extract --chown=spring:spring /extract/extracted/spring-boot-loader/ ./
COPY --from=extract --chown=spring:spring /extract/extracted/snapshot-dependencies/ ./
COPY --from=extract --chown=spring:spring /extract/extracted/application/ ./

USER 10001:10001

EXPOSE 8080

ENV SPRING_PROFILES_ACTIVE=prod \
    APP_STORAGE_ROOT=/app/uploads \
    LANG=C.UTF-8 \
    LC_ALL=C.UTF-8 \
    MALLOC_ARENA_MAX=2 \
    JAVA_TOOL_OPTIONS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError"

# Répétition du démarrage, sans base ni réseau : Java garde les classes déjà lues (application.jsa) et
# le serveur se réveille plus vite. La connexion refusée à la fin est attendue ; les valeurs sont factices.
RUN SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:1/repetition \
    SPRING_DATASOURCE_USERNAME=repetition SPRING_DATASOURCE_PASSWORD=repetition \
    JWT_SECRET=cmVwZXRpdGlvbi1kdS1kZW1hcnJhZ2Utc2Fucy12YWxldXI= \
    APP_CORS_ALLOWED_ORIGINS=https://repetition.invalid SPRING_FLYWAY_ENABLED=false \
    SPRING_JPA_HIBERNATE_DDL_AUTO=none \
    SPRING_JPA_DATABASE_PLATFORM=org.hibernate.dialect.PostgreSQLDialect \
    SPRING_JPA_PROPERTIES_HIBERNATE_BOOT_ALLOW_JDBC_METADATA_ACCESS=false \
    HIKARI_CONNECTION_TIMEOUT_MS=250 \
    java -XX:ArchiveClassesAtExit=application.jsa -jar application.jar > /tmp/repetition.log 2>&1 \
    || test -s application.jsa || echo "Démarrage rapide indisponible, démarrage normal conservé"; \
    rm -f /tmp/repetition.log

# Render injecte PORT ; Spring : server.port=${PORT:8081}
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD curl -fsS "http://127.0.0.1:${PORT:-8080}/actuator/health/liveness" || exit 1

# Forme exec (PID 1 = JVM). extract --layers (Boot 3.3+) → thin application.jar + libs.
# Mémoire plafonnée pour 512 Mo : à 75 % pour les objets seuls, Render coupait le serveur plusieurs fois par jour.
ENTRYPOINT ["java", "-XX:SharedArchiveFile=application.jsa", "-XX:TieredStopAtLevel=1", \
    "-Xms64m", "-Xmx224m", "-Xss512k", "-XX:ReservedCodeCacheSize=64m", "-jar", "application.jar"]
