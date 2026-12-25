# syntax=docker/dockerfile:1

# ---- build ----
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /build
COPY pom.xml .
# One shared, locked Maven cache: services take turns, so later ones reuse earlier downloads.
# Downloads are retried because a dropped connection to Maven Central should not fail the build.
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    for attempt in 1 2 3; do \
      mvn -B -q dependency:go-offline && exit 0; \
      echo "Dependency download failed (attempt $attempt), retrying..."; sleep 10; \
    done; exit 1
COPY src ./src
RUN --mount=type=cache,target=/root/.m2,sharing=locked mvn -B -q package -DskipTests

# ---- run ----
FROM eclipse-temurin:25-jre
RUN groupadd --system app && useradd --system --gid app --home-dir /app app
WORKDIR /app
COPY --from=build /build/target/common-data-service.jar app.jar
# Uploaded images live in a volume mounted here (see docker-compose.yml).
RUN mkdir -p /data/uploads && chown app:app /data/uploads
ENV UPLOADS_DIR=/data/uploads
VOLUME /data/uploads
USER app
ENV PORT=9000 \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 9000
# The JRE image has no curl/wget, so the health check speaks HTTP through bash's /dev/tcp.
HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=5 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/$PORT && printf "GET /actuator/health HTTP/1.0\r\n\r\n" >&3 && grep -q "\"UP\"" <&3'
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
