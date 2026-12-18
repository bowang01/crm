# syntax=docker/dockerfile:1

# Build stage: Maven compiles and packages the jar. Tests and format checks run in CI, not here.
FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q package -DskipTests -Dspotless.check.skip=true

# Run stage: only the JRE and the jar, running as a non-root user
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --no-create-home app
WORKDIR /app
COPY --from=build /build/target/crm-api-*.jar app.jar
USER app
EXPOSE 8080
# The VPS is shared with PostgreSQL and the web server: size the heap from the container limit
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
