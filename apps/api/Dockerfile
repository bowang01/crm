# syntax=docker/dockerfile:1

# Build stage: Maven compiles and packages the jar. Tests and format checks run in CI, not here.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q package -DskipTests -Dspotless.check.skip=true

# Run stage: only the JRE and the jar, running as a non-root user
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --no-create-home app
# The folder of the attachments (a volume in docker-compose.yml) belongs to the app user
RUN mkdir -p /data/files && chown app /data/files
WORKDIR /app
COPY --from=build /build/target/crm-api-*.jar app.jar
USER app
EXPOSE 8080
# The VPS is shared with other projects: size the heap from the container limit (1 GB in
# deploy/docker-compose.prod.yml). 60% leaves room for metaspace, threads and buffers, so the container
# is not killed for going over its limit
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-jar", "/app/app.jar"]
