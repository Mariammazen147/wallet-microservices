# syntax=docker/dockerfile:1
# Build from the repository root:  docker build -f wallet-service/Dockerfile .

# ---- Build stage: compile only this module (and the parent) with Maven ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
# All module POMs are needed because the parent POM lists every module
COPY pom.xml .
COPY api-gateway/pom.xml api-gateway/
COPY user-service/pom.xml user-service/
COPY wallet-service/pom.xml wallet-service/
COPY transfer-service/pom.xml transfer-service/
COPY notification-service/pom.xml notification-service/
COPY wallet-service/src wallet-service/src
RUN --mount=type=cache,target=/root/.m2 mvn -q -pl wallet-service -am package -DskipTests

# ---- Runtime stage: small JRE image, non-root user ----
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
USER app
WORKDIR /app
COPY --from=build /workspace/wallet-service/target/wallet-service-1.0.0.jar app.jar
EXPOSE 8082
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=5 \
  CMD wget -qO- http://localhost:8082/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
