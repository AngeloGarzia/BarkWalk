# Build Maven (contexte = racine du dépôt) puis runtime JRE 21 non-root.
FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY backend/pom.xml backend/pom.xml
COPY backend/src backend/src
COPY backend/config backend/config
RUN mvn -B -pl backend -am package -DskipTests -Dcheckstyle.skip=true -Dspotbugs.skip=true

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 --home /app --shell /usr/sbin/nologin barkwalk \
    && mkdir -p /data/uploads /app \
    && chown -R barkwalk:barkwalk /data/uploads /app
WORKDIR /app
COPY --from=build /src/backend/target/backend-1.0.0-SNAPSHOT.jar /app/app.jar
USER barkwalk
ENV SPRING_PROFILES_ACTIVE=prod \
    STORAGE_LOCAL_PATH=/data/uploads \
    JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=60
EXPOSE 8080
VOLUME /data/uploads
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=5 \
    CMD curl -fsS http://127.0.0.1:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
