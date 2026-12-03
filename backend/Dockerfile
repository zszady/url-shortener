# syntax=docker/dockerfile:1
# Build stage: full JDK + Gradle wrapper. Tests run in CI (Testcontainers needs Docker, not available inside a build).
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN chmod +x gradlew
COPY src src
# Gradle cache mount: the Gradle distribution and dependencies are downloaded once and reused between builds.
# bootJar (not build) produces a single executable jar and does not run tests.
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar

# Runtime stage: JRE only, non-root user. No secrets here: they come from environment variables at run time.
FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /workspace/build/libs/*.jar app.jar
USER app
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
