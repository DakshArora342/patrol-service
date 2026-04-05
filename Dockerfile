# ── Stage 1: Build ────────────────────────────────────────────────────────────
FROM maven:3.9.6-eclipse-temurin-17-alpine AS builder

WORKDIR /build

# Copy dependency manifests first — Docker caches this layer until pom.xml changes.
# If only source code changes, Maven dependencies are NOT re-downloaded.
COPY pom.xml .
RUN mvn dependency:go-offline -B --no-transfer-progress 2>/dev/null || true

# Now copy source and build
COPY src ./src
RUN mvn package -DskipTests -B --no-transfer-progress

# Extract layers from the fat JAR using Spring Boot's layer tools
RUN java -Djarmode=layertools -jar target/patrol-service-*.jar extract --destination /extracted

# ── Stage 2: Runtime ──────────────────────────────────────────────────────────
FROM eclipse-temurin:17-jre-alpine AS runtime

# Security: run as a non-root user — best practice for containerized services
# A compromised container cannot write to the host filesystem or escalate privileges
RUN addgroup -S copmap && adduser -S patrol -G copmap
USER patrol

WORKDIR /app

# Copy layers in order of least-to-most likely to change.
# Docker rebuilds FROM this point only if a layer has changed.
COPY --from=builder --chown=patrol:copmap /extracted/dependencies/ ./
COPY --from=builder --chown=patrol:copmap /extracted/spring-boot-loader/ ./
COPY --from=builder --chown=patrol:copmap /extracted/snapshot-dependencies/ ./
COPY --from=builder --chown=patrol:copmap /extracted/application/ ./

EXPOSE 8080

# JVM tuning for containerized deployment:
ENTRYPOINT ["java", \
   "-XX:+UseContainerSupport", \
   "-XX:MaxRAMPercentage=75.0", \
   "-Djava.security.egd=file:/dev/./urandom", \
   "-XX:+ExitOnOutOfMemoryError", \
   "-Dspring.profiles.active=${SPRING_PROFILE:prod}", \
   "org.springframework.boot.loader.launch.JarLauncher"]