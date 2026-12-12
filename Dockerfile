FROM eclipse-temurin:25-jdk@sha256:a3004be8af9de358fb952d3535a3c3475d16d32430b9dff29f91a6fb8f9c8677 AS build
WORKDIR /source
COPY gradle gradle
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY core/build.gradle.kts core/build.gradle.kts
COPY app/build.gradle.kts app/build.gradle.kts
# Cache plugin/dependency resolution independently of application source changes.
RUN bash ./gradlew :app:dependencies --configuration runtimeClasspath --no-daemon --console=plain
COPY core/src/main core/src/main
COPY app/src/main app/src/main
RUN bash ./gradlew packageApp --no-daemon --console=plain

FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a
WORKDIR /app
COPY --from=build --chown=10001:10001 /source/app/build/quarkus-app/ ./
USER 10001:10001
ENV KAVACH_HOST=0.0.0.0 AWS_IGNORE_CONFIGURED_ENDPOINT_URLS=true
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "quarkus-run.jar"]
